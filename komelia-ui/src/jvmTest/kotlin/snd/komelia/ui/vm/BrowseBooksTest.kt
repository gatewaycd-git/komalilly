// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.book.BooksFilterState.BooksSort
import snd.komelia.ui.fake
import snd.komelia.ui.series.SeriesBooksState
import snd.komelia.ui.series.SeriesBooksState.BooksData
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.cut
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Browse › Books, and the books on a series' page: page by page or without end, the A–Z strip, choosing several. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowseBooksTest {
    private val l1 = KomgaLibraryId("l1")
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)

    // the server: two series, Alpha with 45 books and Zeta with 15
    private var books = List(45) { TestData.book("a$it", series = "alpha", number = it.toFloat()) } +
        List(15) { TestData.book("z$it", series = "zeta", number = it.toFloat()) }
    private var gate: CompletableDeferred<Unit>? = null
    private val asked = mutableListOf<Pair<String?, KomgaPageRequest>>()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getDownloadedBookList" -> suspending(args) {
                val search = args[0] as KomgaBookSearch
                val request = args[1] as KomgaPageRequest
                asked += search.fullTextSearch to request
                val found = books.filter { book ->
                    val condition = search.condition.toString()
                    val inSeries = "SeriesId" !in condition || "=${book.seriesId.value})" in condition
                    val letter = Regex("""BeginsWith\(\w+=(\w)\)""").find(condition)?.groupValues?.get(1).orEmpty()
                    inSeries && book.metadata.title.startsWith(letter, ignoreCase = true) &&
                        book.metadata.title.startsWith(search.fullTextSearch.orEmpty())
                }
                val answer = cut(found, request)
                if (request.size != 1) gate?.await()
                answer
            }

            "getBookList" -> suspending(args) {
                cut(books.filter { it.seriesId.value == "alpha" }, args[2] as KomgaPageRequest)
            }

            else -> error("unexpected ${method.name}")
        }
    }
    private val seriesApi = fake<KomgaSeriesApi> { _, args ->
        suspending(args) { TestData.page(listOf("Alpha", "Zeta").map { TestData.series(it.lowercase(), title = it) }) }
    }
    private val referentialApi = fake<KomgaReferentialApi> { method, args ->
        val nothing = emptyList<Any>()
        suspending(args) { if (method.name.startsWith("getAuthors")) TestData.page(nothing) else nothing }
    }

    private fun TestScope.state(endless: Boolean, ofSeries: Boolean = false): SeriesBooksState {
        val settings = Store<CommonSettingsRepository>(mapOf("EndlessScroll" to endless, "BookPageLoadSize" to 20))
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val state = SeriesBooksState(
            series = MutableStateFlow(if (ofSeries) TestData.series("alpha") else null),
            settingsRepository = settings.repo, notifications = AppNotifications(), bookApi = bookApi, events = events,
            taskEmitter = null,
            screenModelScope = scope,
            cardWidth = MutableStateFlow(170.dp), referentialApi = referentialApi,
            libraries = if (ofSeries) null else MutableStateFlow(listOf(l1)), seriesApi = seriesApi,
        )
        scope.launch { state.initialize() }
        return state
    }

    private fun SeriesBooksState.data() = assertIs<LoadState.Success<BooksData>>(state.value).value
    private fun SeriesBooksState.shown() = data().books.map { it.id.value }

    @Test
    fun `without end each part follows the one before, and what is chosen stays chosen`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        state.onBookSelect(state.data().books.first())
        repeat(4) {
            state.loadMore()
            advanceUntilIdle()
        }
        assertEquals(books.map { it.id.value }, state.shown())
        assertEquals(listOf("a0") to true, state.data().selectedBooks.map { it.id.value } to state.data().selectionMode)
        state.onBookSelect(state.data().books.first())
        assertEquals(false, state.data().selectionMode, "nothing chosen any more")
    }

    @Test
    fun `scrolled far down, a change on the server keeps all that was there`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        state.loadMore()
        advanceUntilIdle()
        assertEquals(40, state.data().books.size)
        events.emit(KomgaEvent.BookChanged(KomgaBookId("a3"), KomgaSeriesId("alpha"), l1))
        advanceUntilIdle()
        assertEquals("a0" to 40, state.shown().first() to state.data().books.size)
    }

    /** Seen on 24 Dec: opened while a new library was still being read, it stayed at the 34 books there were then. */
    @Test
    fun `books that a scan finds later are listed, on a series' page too`() = runTest {
        val all = books
        books = all.filter { it.id.value in listOf("a0", "a1") }
        val browse = state(endless = true)
        val page = state(endless = true, ofSeries = true)
        advanceUntilIdle()
        assertEquals(listOf(2, 2), listOf(browse, page).map { it.data().totalBooks })
        books = all
        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("alpha"), l1))
        advanceUntilIdle()
        assertEquals(listOf(60, 45), listOf(browse, page).map { it.data().totalBooks })
        assertEquals(setOf('A', 'Z'), browse.letters.value?.filter { it.second != null }?.toMap()?.keys)
    }

    @Test
    fun `the letters are counted again when there are more or fewer books, not at every change`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        val counts = { asked.count { it.second.size == 1 } }
        val before = counts()
        events.emit(KomgaEvent.BookChanged(KomgaBookId("a3"), KomgaSeriesId("alpha"), l1))
        advanceUntilIdle()
        assertEquals(before, counts())
        advanceTimeBy(1_500) // the pause between two reloads
        books = books.drop(1)
        events.emit(KomgaEvent.BookDeleted(KomgaBookId("a0"), KomgaSeriesId("alpha"), l1))
        advanceUntilIdle()
        assertEquals(mapOf('A' to 0, 'Z' to 44), state.letters.value?.filter { it.second != null }?.toMap())
        val afterDelete = counts()
        state.reload()
        advanceUntilIdle()
        assertEquals(true, counts() > afterDelete, "asked for by hand")
    }

    @Test
    fun `a slow next part doesn't bring back the list from before a search`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        gate = slow
        state.loadMore()
        gate = null
        state.filterState.onSearchTermChange("z")
        advanceUntilIdle()
        assertEquals(15, state.data().books.size)
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(books.filter { it.id.value.startsWith("z") }.map { it.id.value }, state.shown())
    }

    @Test
    fun `choosing ends when none of the chosen is listed any more`() = runTest {
        val state = state(endless = true)
        state.filterState.onSearchTermChange("z")
        advanceUntilIdle()
        state.data().books.take(2).forEach { state.onBookSelect(it) }
        val all = books
        books = all.filter { it.id.value != "z0" }
        state.reload()
        assertEquals(listOf("z1") to true, state.data().selectedBooks.map { it.id.value } to state.data().selectionMode)
        books = all.filter { it.id.value.startsWith("a") }
        state.reload()
        assertEquals(0 to false, state.data().books.size to state.data().selectionMode)
        state.setSelectionMode(true)
        state.reload()
        assertEquals(true, state.data().selectionMode, "nothing chosen yet: that is only its beginning")
    }

    @Test
    fun `a book chosen while the next part loads stays chosen`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        gate = slow
        state.loadMore()
        state.onBookSelect(state.data().books[2])
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(40, state.data().books.size)
        assertEquals(listOf("a2") to true, state.data().selectedBooks.map { it.id.value } to state.data().selectionMode)
    }

    @Test
    fun `a slow answer to a change doesn't bring back the list from before a search`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        gate = slow
        events.emit(KomgaEvent.BookChanged(KomgaBookId("a3"), KomgaSeriesId("alpha"), l1))
        runCurrent()
        gate = null
        state.filterState.onSearchTermChange("z")
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(books.filter { it.id.value.startsWith("z") }.map { it.id.value }, state.shown())
    }

    @Test
    fun `the letters are the series' by number and the books' by title, and lead to the first of each`() = runTest {
        val state = state(endless = true)
        advanceUntilIdle()
        val used = { state.letters.value?.filter { it.second != null }?.toMap() }
        assertEquals(mapOf('A' to 0, 'Z' to 45), used())
        assertEquals(mapOf(KomgaSeriesId("alpha") to 'A', KomgaSeriesId("zeta") to 'Z'), state.seriesLetters.value)
        assertEquals(45, state.loadUpTo(45))
        assertEquals("z0", state.shown()[45])
        state.filterState.onSortOrderChange(BooksSort.TITLE_DESC)
        advanceUntilIdle()
        assertEquals(mapOf('Z' to 0, 'A' to 15), used())
        state.filterState.onSortOrderChange(BooksSort.DATE_ADDED_DESC)
        advanceUntilIdle()
        assertEquals(emptyList(), state.letters.value)
    }

    @Test
    fun `with page numbers a letter opens its page, and another size starts over`() = runTest {
        val state = state(endless = false)
        advanceUntilIdle()
        assertEquals(5, state.loadUpTo(45))
        assertEquals(3 to "z0", state.data().currentPage to state.shown()[5])
        state.setSelectionMode(true)
        state.onPageChange(2)
        advanceUntilIdle()
        assertEquals("a20" to false, state.shown().first() to state.data().selectionMode)
        state.onBookPageSizeChange(50)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 50), state.data().let { listOf(it.currentPage, it.totalPages, it.books.size) })
    }

    @Test
    fun `a series' page lists its own books, and follows only its own changes`() = runTest {
        val state = state(endless = true, ofSeries = true)
        advanceUntilIdle()
        assertEquals(45 to 3, state.data().totalBooks to state.data().totalPages)
        books = books.drop(1)
        events.emit(KomgaEvent.BookChanged(KomgaBookId("z1"), KomgaSeriesId("zeta"), l1))
        advanceUntilIdle()
        assertEquals("a0", state.shown().first())
        events.emit(KomgaEvent.BookDeleted(KomgaBookId("a0"), KomgaSeriesId("alpha"), l1))
        advanceUntilIdle()
        assertEquals("a1", state.shown().first())
    }
}
