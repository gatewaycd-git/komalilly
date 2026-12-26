// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import androidx.compose.ui.unit.dp
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.KomgaSettingsApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.book.BookViewModel
import snd.komelia.ui.collection.CollectionViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.library.LibrarySeriesTabState
import snd.komelia.ui.oneshot.OneshotViewModel
import snd.komelia.ui.readlist.ReadListViewModel
import snd.komelia.ui.search.SearchViewModel
import snd.komelia.ui.settings.server.ServerSettingsViewModel
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.settings.KomgaSettings
import snd.komga.client.settings.KomgaSettingsUpdateRequest
import snd.komga.client.settings.KomgaThumbnailSize
import snd.komga.client.settings.SettingMultiSource
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

/** Answers that come late, or not at all: what a slow server, or one in trouble, does to the pages. */
@OptIn(ExperimentalCoroutinesApi::class)
class LateAnswersTest {
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val at = Instant.parse(TestData.DATE)

    private suspend fun TestScope.start() {
        readServerMessages()
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun request(args: Array<Any?>) = args.filterIsInstance<KomgaPageRequest>().single()

    @Test
    fun `a search the server can't answer says so, and the next one shows its results`() = runTest {
        start()
        var down = true
        val seriesApi = fake<KomgaSeriesApi> { _, args ->
            suspending(args) { if (down) error("server error") else TestData.page(listOf(TestData.series("s1"))) }
        }
        val bookApi = fake<KomgaBookApi> { _, args ->
            suspending(args) { if (down) error("server error") else TestData.page(listOf(TestData.book("b1"))) }
        }
        val model = fresh {
            SearchViewModel(
                seriesApi, bookApi, notifications, MutableStateFlow(emptyList()),
                Store<CommonSettingsRepository>().repo,
            )
        }
        model.initialize("batman")
        runCurrent()
        val first = model.state.value

        down = false
        model.query = "batman year one"
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        advanceTimeBy(1000)
        runCurrent()

        assertEquals(1, model.seriesResults.size)
        assertIs<LoadState.Success<Unit>>(model.state.value)
        assertIs<LoadState.Error>(first)
    }

    @Test
    fun `a book's page opened with the server down shows the error, and works once it is back`() = runTest {
        start()
        var down = true
        val bookApi = fake<KomgaBookApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getOne" -> suspending(args) { if (down) error("server error") else TestData.book("b1") }
                "getAllReadListsByBook" -> suspending(args) { emptyList<KomgaReadList>() }
                else -> error("unexpected ${method.name}")
            }
        }
        val model = fresh {
            BookViewModel(
                null, KomgaBookId("b1"), bookApi, notifications, events,
                MutableStateFlow(listOf(TestData.library("l1"))), null, Store<CommonSettingsRepository>().repo, fake(),
            )
        }
        val opened = runCatching { model.initialize() }
        assertIs<LoadState.Error>(model.state.value)
        assertEquals(null, opened.exceptionOrNull())

        down = false
        model.reload()
        runCurrent()
        assertIs<LoadState.Success<Unit>>(model.state.value)
        assertEquals("l1", model.library?.id?.value)
    }

    /** Found 24 Dec: "Not available right now" for a book downloaded on this very page, once its server went away. */
    @Test
    fun `a page built anew as the server goes away has the book as it is by now`() = runTest {
        start()
        val before = TestData.book("b1").copy(downloaded = false)
        val libraries = MutableStateFlow(listOf(TestData.library("l1")))
        var asked = 0
        var gone = false
        val bookApi = fake<KomgaBookApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getOne" -> suspending(args) {
                    asked++
                    if (gone) error("no answer") else before.copy(downloaded = true)
                }
                "getAllReadListsByBook" -> suspending(args) { emptyList<KomgaReadList>() }
                else -> error("unexpected ${method.name}")
            }
        }
        fun page(isOld: Boolean) = fresh {
            BookViewModel(
                before, KomgaBookId("b1"), bookApi, notifications, events, libraries, null,
                Store<CommonSettingsRepository>().repo, fake(), isOld = isOld,
            )
        }

        val opened = page(isOld = false)
        opened.initialize()
        runCurrent()
        assertEquals(0, asked, "a page just opened has the book from the list")

        val anew = page(isOld = true)
        anew.initialize()
        runCurrent()
        assertEquals(true, anew.book.value?.downloaded)
        assertIs<LoadState.Success<Unit>>(anew.state.value)

        gone = true
        val unanswered = page(isOld = true)
        unanswered.initialize()
        runCurrent()
        assertEquals(before, unanswered.book.value)
        assertIs<LoadState.Success<Unit>>(unanswered.state.value)
    }

    @Test
    fun `a one-shot's page built anew has the book as it is by now`() = runTest {
        start()
        val before = TestData.book("b1").copy(downloaded = false)
        val bookApi = fake<KomgaBookApi> { method, args ->
            if (method.name.startsWith("getOne")) suspending(args) { before.copy(downloaded = true) }
            else suspending(args) { emptyList<KomgaReadList>() }
        }
        val seriesApi = fake<KomgaSeriesApi> { method, args ->
            if (method.name.startsWith("getOneSeries")) suspending(args) { TestData.series("s1") }
            else suspending(args) { emptyList<KomgaCollection>() }
        }
        val model = fresh {
            OneshotViewModel(
                TestData.series("s1"), before, KomgaSeriesId("s1"), seriesApi, bookApi, events, notifications,
                MutableStateFlow(listOf(TestData.library("l1"))), null, Store<CommonSettingsRepository>().repo, fake(),
                fake(), isOld = true,
            )
        }
        model.initialize()
        runCurrent()
        assertEquals(true, model.book.value?.downloaded)
        assertIs<LoadState.Success<Unit>>(model.state.value)
    }

    @Test
    fun `a one-shot opened before the libraries are known is shown once they are`() = runTest {
        start()
        val libraries = MutableStateFlow(emptyList<KomgaLibrary>())
        val model = fresh {
            OneshotViewModel(
                TestData.series("s1"), TestData.book("b1"), KomgaSeriesId("s1"), fake(), fake(), events, notifications,
                libraries, null, Store<CommonSettingsRepository>().repo, fake(), fake(),
            )
        }
        model.initialize()
        runCurrent()
        libraries.value = listOf(TestData.library("l1"))
        runCurrent()
        assertIs<LoadState.Success<Unit>>(model.state.value)
        assertEquals("l1", model.library.value?.id?.value)
    }

    @Test
    fun `the remember-me key is renewed once`() = runTest {
        start()
        val sent = mutableListOf<KomgaSettingsUpdateRequest>()
        val api = fake<KomgaSettingsApi> { method, args ->
            when (method.name) {
                "getSettings" -> suspending(args) {
                    KomgaSettings(
                        false, false, 365, KomgaThumbnailSize.DEFAULT, 1, SettingMultiSource(25600, null, 25600),
                        SettingMultiSource(null, null, null),
                    )
                }

                else -> {
                    sent += args[0] as KomgaSettingsUpdateRequest
                    Unit
                }
            }
        }
        val model = fresh {
            ServerSettingsViewModel(notifications, api, fake(), fake(), { emptyList() }, fake(), fake())
        }
        model.initialize()
        model.onRenewRememberMeKeyChange(true)
        model.updateSettings()
        runCurrent()
        model.onDeleteEmptyCollectionsChange(true)
        model.updateSettings()
        runCurrent()

        assertEquals(listOf(true, false), sent.map { it.renewRememberMeKey is PatchValue.Some })
    }

    @Test
    fun `more series asked for before the filter changed don't get into the new list`() = runTest {
        start()
        var late: CompletableDeferred<Unit>? = null
        val seriesApi = fake<KomgaSeriesApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getSeriesList" -> suspending(args) {
                    val asked = args.joinToString()
                    if ("batman" in asked) TestData.page(listOf(TestData.series("batman")))
                    else if (request(args).pageIndex == 1) {
                        late?.await()
                        TestData.page(listOf(TestData.series("other3")), total = 3).copy(totalPages = 2, number = 1)
                    } else TestData.page(listOf(TestData.series("other1"), TestData.series("other2")), total = 3)
                        .copy(totalPages = 2)
                }

                else -> suspending(args) { null }
            }
        }
        val settings = Store<CommonSettingsRepository>(mapOf("EndlessScroll" to true, "SeriesPageLoadSize" to 2))
        val model = fresh {
            LibrarySeriesTabState(
                seriesApi, fake<KomgaReferentialApi> { _, args -> suspending(args) { emptyList<String>() } },
                notifications, events, settings.repo, MutableStateFlow(emptyList()), null, MutableStateFlow(100.dp),
            )
        }
        model.initialize()
        runCurrent()
        assertEquals(listOf("other1", "other2"), model.series.map { it.id.value })

        late = CompletableDeferred()
        model.loadMore()
        runCurrent()
        model.filterState.onSearchTermChange("batman")
        runCurrent()
        assertEquals(listOf("batman"), model.series.map { it.id.value })
        late.complete(Unit)
        runCurrent()

        assertEquals(listOf("batman"), model.series.map { it.id.value })
    }
}
