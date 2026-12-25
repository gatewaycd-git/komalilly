// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.defaultRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.KomfSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.fake
import snd.komelia.ui.series.SeriesViewModel
import snd.komelia.ui.series.SeriesViewModel.NextRead.Kind
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.book
import snd.komelia.ui.vm.TestData.page
import snd.komelia.ui.vm.TestData.series
import snd.komf.client.KomfMangaBakaClient
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** A series page: its main button (start, continue or read again), loading the series, and Komga's changes. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesViewModelTest {
    // the series' books on the server, in number order
    private var books = listOf<KomeliaBook>()
    private var booksFail = false
    private var seriesLoads = 0
    private var seriesFail = false
    private val libraries = MutableStateFlow(listOf(TestData.library("l1")))

    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private var komf = Store<KomfSettingsRepository>()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name) {
            "getBookList" -> suspending(args) { if (booksFail) error("server down") else page(books) }
            else -> error("unexpected ${method.name}")
        }
    }

    private val seriesApi = fake<KomgaSeriesApi> { method, args ->
        // a function taking a value class (an id) has a suffix on its name: getOneSeries-abc12
        when (method.name.substringBefore('-')) {
            "getOneSeries" -> suspending(args) {
                if (seriesFail) error("no answer")
                seriesLoads++
                series("s1")
            }

            "getAllCollectionsBySeries" -> suspending(args) { emptyList<Any>() }
            else -> error("unexpected ${method.name}")
        }
    }

    // the books list's filters: no tags or authors
    private val referentialApi = fake<KomgaReferentialApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getAuthors" -> suspending(args) { page(emptyList<Any>()) }
            else -> suspending(args) { emptyList<Any>() }
        }
    }

    /** A Komf that doesn't answer: nothing listens on port 1. */
    private val komfClient = KomfMangaBakaClient(HttpClient(OkHttp) { defaultRequest { url("http://127.0.0.1:1/") } })

    private fun TestScope.seriesPage(given: KomeliaSeries? = null, isOld: Boolean = false): SeriesViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return fresh {
            SeriesViewModel(
                series = given,
                libraries = libraries,
                seriesId = KomgaSeriesId("s1"),
                notifications = notifications,
                events = events,
                seriesApi = seriesApi,
                taskEmitter = null,
                offlineBookRepository = null,
                komfMangaBakaClient = komfClient,
                komfSettingsRepository = komf.repo,
                bookApi = bookApi,
                collectionApi = fake<KomgaCollectionsApi>(),
                referentialApi = referentialApi,
                settingsRepository = Store<CommonSettingsRepository>().repo,
                defaultTab = SeriesViewModel.SeriesTab.BOOKS,
                isOld = isOld,
            )
        }
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    @Test
    fun `opening a series raises no notice`() = runTest {
        books = listOf(book("b1"))
        val page = seriesPage(series("s1"))

        page.initialize()

        assertEquals(emptyList(), notifications.getNotifications().first().toList())
    }

    /** The page is built anew as its server goes away or comes back, with the series as it was when it was opened. */
    @Test
    fun `a page built anew has the series as it is by now, or keeps what it has`() = runTest {
        val before = series("s1").copy(booksCount = 99)

        val opened = seriesPage(before)
        opened.initialize()
        assertEquals(0, seriesLoads)
        assertEquals(99, opened.series.value?.booksCount)

        val anew = seriesPage(before, isOld = true)
        anew.initialize()
        assertEquals(1, seriesLoads)
        assertEquals(series("s1").booksCount, anew.series.value?.booksCount)

        seriesFail = true
        val unanswered = seriesPage(before, isOld = true)
        unanswered.initialize()
        assertEquals(99, unanswered.series.value?.booksCount)
        assertIs<LoadState.Success<Unit>>(unanswered.state.value)
    }

    // --- The main button

    @Test
    fun `Continue opens the book read last, not the lowest-numbered one begun`() = runTest {
        books = listOf(
            book("b1", number = 1f, progress = 3 to "2026-11-01T10:00:00Z"),
            book("b2", number = 2f, progress = 9 to "2026-12-01T10:00:00Z"),
            book("b3", number = 3f),
        )
        val page = seriesPage()

        page.refreshNextRead()

        assertEquals(Kind.CONTINUE, page.nextRead.value?.kind)
        assertEquals("b2", page.nextRead.value?.book?.id?.value)
    }

    @Test
    fun `nothing begun, Start opens the first book not read`() = runTest {
        books = listOf(
            book("b1", number = 1f, progress = 10 to "2026-11-01T10:00:00Z", completed = true),
            book("b2", number = 2f),
            book("b3", number = 3f),
        )
        val page = seriesPage()

        page.refreshNextRead()

        assertEquals(Kind.START, page.nextRead.value?.kind)
        assertEquals("b2", page.nextRead.value?.book?.id?.value)
    }

    @Test
    fun `everything read, Read again opens the first book`() = runTest {
        books = (1..3).map {
            book("b$it", number = it.toFloat(), progress = 10 to "2026-11-0${it}T10:00:00Z", completed = true)
        }
        val page = seriesPage()

        page.refreshNextRead()

        assertEquals(Kind.AGAIN, page.nextRead.value?.kind)
        assertEquals("b1", page.nextRead.value?.book?.id?.value)
    }

    @Test
    fun `a series with no books has no button`() = runTest {
        val page = seriesPage()

        page.refreshNextRead()

        assertNull(page.nextRead.value)
    }

    @Test
    fun `books that can't load keep the button as it was`() = runTest {
        books = listOf(book("b1"))
        val page = seriesPage()
        page.refreshNextRead()

        booksFail = true
        page.refreshNextRead()

        assertEquals("b1", page.nextRead.value?.book?.id?.value)
    }

    @Test
    fun `reading progress anywhere moves the button on`() = runTest {
        books = listOf(book("b1", number = 1f), book("b2", number = 2f))
        val page = seriesPage(series("s1"))
        page.initialize()
        assertEquals(Kind.START, page.nextRead.value?.kind)

        books = listOf(book("b1", number = 1f, progress = 4 to "2026-12-03T10:00:00Z"), book("b2", number = 2f))
        events.emit(KomgaEvent.ReadProgressChanged(KomgaBookId("b1"), KomgaUserId("u1")))

        assertEquals(Kind.CONTINUE, page.nextRead.value?.kind)
    }

    // --- Loading the series

    @Test
    fun `a series handed over isn't loaded again`() = runTest {
        val page = seriesPage(series("s1"))

        page.initialize()

        assertIs<LoadState.Success<Unit>>(page.state.value)
        assertEquals(0, seriesLoads)
        assertEquals(KomgaLibraryId("l1"), page.library.value?.id)
    }

    @Test
    fun `a series not handed over is loaded`() = runTest {
        val page = seriesPage()

        page.initialize()

        assertIs<LoadState.Success<Unit>>(page.state.value)
        assertEquals(1, seriesLoads)
    }

    @Test
    fun `a series whose library isn't known shows the page's error`() = runTest {
        val page = seriesPage(series("s1", library = "gone"))

        page.initialize()

        assertIs<LoadState.Error>(page.state.value)
    }

    @Test
    fun `MangaBaka tags that can't load leave the page standing, with a notice`() = runTest {
        komf = Store(mapOf("KomfEnabled" to true, "MangaBakaEnabled" to true))
        val page = seriesPage(series("s1"))

        page.initialize()

        assertIs<LoadState.Success<Unit>>(page.state.value)
        val notices = notifications.getNotifications().first().map { (it as AppNotification.Error).message }
        assertEquals(1, notices.size, notices.toString())
    }

    // --- Komga's changes

    @Test
    fun `a change to this series reloads it, another series' doesn't`() = runTest {
        val page = seriesPage(series("s1"))
        page.initialize()

        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("s2"), KomgaLibraryId("l1")))
        assertEquals(0, seriesLoads)
        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("s1"), KomgaLibraryId("l1")))
        advanceUntilIdle()

        assertEquals(1, seriesLoads)
    }

    @Test
    fun `while the page isn't shown, a change waits until it is`() = runTest {
        val page = seriesPage(series("s1"))
        page.initialize()
        page.stopKomgaEventHandler()

        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("s1"), KomgaLibraryId("l1")))
        advanceUntilIdle()
        assertEquals(0, seriesLoads)

        page.startKomgaEventHandler()
        advanceUntilIdle()
        assertEquals(1, seriesLoads)
    }
}
