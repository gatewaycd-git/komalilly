// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.book.BookViewModel
import snd.komelia.ui.collection.CollectionViewModel
import snd.komelia.ui.fake
import snd.komelia.ui.oneshot.OneshotViewModel
import snd.komelia.ui.readlist.ReadListViewModel
import snd.komelia.ui.search.SearchViewModel
import snd.komelia.ui.search.SearchViewModel.SearchResultsTab
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData.cut
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The pages that list what Komga has: search, a read list, a collection; and a book's and a one-shot's own page. */
@OptIn(ExperimentalCoroutinesApi::class)
class ListPagesTest {
    private val date = Instant.parse(TestData.DATE)
    private val l1 = KomgaLibraryId("l1")
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val libraries = MutableStateFlow(listOf(TestData.library("l1")))
    private val settings = Store<CommonSettingsRepository>(mapOf("CardWidth" to 170))

    // the server
    private var books = List(25) { TestData.book("b$it", number = it.toFloat()) }
    private var series = List(12) { TestData.series("s$it") }
    private val asked = mutableListOf<String>()
    private val saved = mutableListOf<Any?>()
    private var gate: CompletableDeferred<Unit>? = null

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getBookList" -> suspending(args) {
                val text = (args[0] as? KomgaBookSearch)?.fullTextSearch.orEmpty()
                asked += "books '$text' ${(args[1] as? KomgaPageRequest)?.pageIndex}"
                gate?.await()
                cut(books.filter { text in it.id.value }, args[1] as? KomgaPageRequest)
            }

            "getOne" -> suspending(args) { books.first { it.id.value == args[0] } }
            "getAllReadListsByBook" -> suspending(args) { emptyList<Any>() }
            "isContentLocal" -> suspending(args) { true }
            else -> error("unexpected ${method.name}")
        }
    }
    private val seriesApi = fake<KomgaSeriesApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getSeriesList" -> suspending(args) {
                val text = (args[0] as KomgaSeriesSearch).fullTextSearch.orEmpty()
                asked += "series '$text' ${(args[1] as KomgaPageRequest).pageIndex}"
                cut(series.filter { text in it.id.value }, args[1] as KomgaPageRequest)
            }

            "getOneSeries" -> suspending(args) { series.first { it.id.value == args[0] } }
            "getAllCollectionsBySeries" -> suspending(args) { emptyList<Any>() }
            else -> error("unexpected ${method.name}")
        }
    }
    private val readListApi = fake<KomgaReadListApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getOne" -> suspending(args) {
                KomgaReadList(KomgaReadListId("r"), "Read", "", true, books.map { it.id }, date, date, false)
            }

            "getBooksForReadList" -> suspending(args) { cut(books, args[2] as KomgaPageRequest) }
            "updateOne" -> suspending(args) { saved += args[1]; Unit }
            "deleteOne" -> suspending(args) { saved += "deleted ${args[0]}"; Unit }
            else -> error("unexpected ${method.name}")
        }
    }
    private val collectionApi = fake<KomgaCollectionsApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getOne" -> suspending(args) {
                KomgaCollection(KomgaCollectionId("c"), "Collected", true, series.map { it.id }, date, date, false)
            }

            "getSeriesForCollection" -> suspending(args) { cut(series, args[2] as KomgaPageRequest) }
            "updateOne" -> suspending(args) { saved += args[1]; Unit }
            "deleteOne" -> suspending(args) { saved += "deleted ${args[0]}"; Unit }
            else -> error("unexpected ${method.name}")
        }
    }

    private fun TestScope.start() = Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun search() = fresh { SearchViewModel(seriesApi, bookApi, notifications, libraries, settings.repo) }

    private fun readList() = fresh {
        ReadListViewModel(KomgaReadListId("r"), readListApi, bookApi, null, notifications, events, flowOf(170.dp))
    }

    private fun collection() = fresh {
        CollectionViewModel(
            KomgaCollectionId("c"), collectionApi, notifications, seriesApi, events, null, flowOf(170.dp)
        )
    }

    // ------------------------------------------------------------------------------------------------------ search
    /** The field's text, as the screen changes it: Compose tells of it between two pictures. */
    private fun SearchViewModel.typed(text: String) {
        query = text
        Snapshot.sendApplyNotifications()
    }

    @Test
    fun `search shows both kinds, and pages through each`() = runTest {
        start()
        val search = search()
        search.initialize("s1")
        assertEquals(listOf("s1", "s10", "s11"), search.seriesResults.map { it.id.value })
        assertEquals(SearchResultsTab.SERIES, search.currentTab)

        search.typed("")
        advanceUntilIdle()
        assertEquals(10 to 2, search.seriesResults.size to search.seriesTotalPages)
        assertEquals(10 to 3, search.bookResults.size to search.bookTotalPages)
        search.onSeriesPageChange(2)
        search.onBookPageChange(3)
        advanceUntilIdle()
        assertEquals(listOf("s10", "s11"), search.seriesResults.map { it.id.value })
        assertEquals(5 to 3, search.bookResults.size to search.bookCurrentPage)
        assertIs<LoadState.Success<Unit>>(search.state.value)
    }

    @Test
    fun `with books only the books are shown, and with series again the chosen tab`() = runTest {
        start()
        val search = search()
        search.initialize("b2")
        assertEquals(SearchResultsTab.BOOKS, search.currentTab)
        search.typed("s")
        advanceUntilIdle()
        assertEquals(SearchResultsTab.SERIES, search.currentTab)
        search.onSearchTypeChange(SearchResultsTab.BOOKS)
        search.typed("s1")
        advanceUntilIdle()
        assertEquals(SearchResultsTab.BOOKS, search.currentTab, "the user's own choice stays")
    }

    @Test
    fun `typing on asks once, and a search still running is given up`() = runTest {
        start()
        val search = search()
        search.initialize("b1")
        asked.clear()
        for (typed in listOf("b", "b2", "b22")) {
            search.typed(typed)
            advanceTimeBy(100)
        }
        advanceUntilIdle()
        assertEquals(setOf("books 'b22' 0", "series 'b22' 0"), asked.toSet())

        gate = CompletableDeferred()
        search.typed("b3")
        advanceTimeBy(1.seconds)
        val slow = gate
        gate = null
        search.typed("b4")
        advanceTimeBy(1.seconds)
        slow?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("b4"), search.bookResults.map { it.id.value })
    }

    @Test
    fun `coming back to the search keeps what was found`() = runTest {
        start()
        val search = search()
        search.initialize("b1")
        asked.clear()
        search.initialize(null)
        search.initialize("b1")
        advanceUntilIdle()
        assertEquals(emptyList(), asked)
    }

    // -------------------------------------------------------------------------------------- read list, collection
    @Test
    fun `a read list is shown in pages, all of it while it is edited`() = runTest {
        start()
        val list = readList().also { it.initialize() }
        advanceUntilIdle()
        assertEquals("Read", list.readList?.name)
        list.onPageSizeChange(10)
        list.onPageChange(3)
        advanceUntilIdle()
        assertEquals(3 to 3, list.currentBookPage to list.totalBookPages)
        assertEquals(25 to 5, list.totalBookCount to list.books.size)

        list.onBookSelect(list.books.first())
        advanceUntilIdle()
        assertEquals(true to 25, list.isInEditMode to list.books.size)
        list.onBookSelect(list.books[20])
        assertEquals(emptyList(), list.selectedBooks, "chosen again: no longer selected")
        list.setEditMode(false)
        advanceUntilIdle()
        assertEquals(1 to 10, list.currentBookPage to list.books.size)
    }

    @Test
    fun `when the last page is no more, the one before it is shown`() = runTest {
        start()
        val list = readList().also { it.initialize() }
        list.onPageSizeChange(10)
        list.onPageChange(3)
        val page = collection().also { it.initialize() }
        page.onPageSizeChange(5)
        page.onPageChange(3)
        advanceUntilIdle()

        books = books.take(20)
        series = series.take(10)
        events.emit(KomgaEvent.BookDeleted(KomgaBookId("b24"), KomgaSeriesId("s1"), l1))
        events.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId("s11"), l1))
        advanceUntilIdle()

        assertEquals(Triple(2, 2, 10), Triple(list.currentBookPage, list.totalBookPages, list.books.size))
        assertEquals(Triple(2, 2, 5), Triple(page.currentSeriesPage, page.totalSeriesPages, page.series.size))
    }

    @Test
    fun `a read list's new order is saved once the book is let go`() = runTest {
        start()
        val list = readList().also { it.initialize() }
        list.setEditMode(true)
        advanceUntilIdle()
        saved.clear()
        list.onSeriesReorderDragStateChange(true)
        list.onBookReorder(0, 2)
        advanceUntilIdle()
        assertEquals(emptyList(), saved)
        list.onSeriesReorderDragStateChange(false)
        advanceUntilIdle()
        val order = assertIs<PatchValue.Some<List<KomgaBookId>>>((saved.single() as KomgaReadListUpdateRequest).bookIds)
        assertEquals(listOf("b1", "b2", "b0", "b3"), order.value.take(4).map { it.value })
        assertEquals(books.map { it.id }.toSet(), order.value.toSet(), "none is lost")
    }

    @Test
    fun `a read list follows Komga's changes, not while a book is dragged`() = runTest {
        start()
        val list = readList().also { it.initialize() }
        advanceUntilIdle()
        books = books.drop(1)
        events.emit(KomgaEvent.ReadListChanged(KomgaReadListId("another"), emptyList()))
        advanceUntilIdle()
        assertEquals(25, list.books.size)
        list.onSeriesReorderDragStateChange(true)
        events.emit(KomgaEvent.BookDeleted(KomgaBookId("b0"), KomgaSeriesId("s1"), l1))
        advanceUntilIdle()
        assertEquals(25, list.books.size)
        list.onSeriesReorderDragStateChange(false)
        advanceUntilIdle()
        assertEquals(24, list.books.size)
        list.onReadListDelete()
        advanceUntilIdle()
        assertEquals("deleted r", saved.last())
    }

    @Test
    fun `a collection is paged, edited whole, put in order and followed`() = runTest {
        start()
        val page = collection().also { it.initialize() }
        page.onPageSizeChange(5)
        page.onPageChange(3)
        advanceUntilIdle()
        assertEquals("Collected", page.collection?.name)
        assertEquals(3 to 3, page.currentSeriesPage to page.totalSeriesPages)
        assertEquals(12 to 2, page.totalSeriesCount to page.series.size)
        page.onSeriesSelect(page.series.first())
        advanceUntilIdle()
        assertEquals(listOf("s10"), page.selectedSeries.map { it.id.value })
        saved.clear()
        page.onSeriesReorderDragStateChange(true)
        page.onSeriesReorder(11, 0)
        page.onSeriesReorderDragStateChange(false)
        advanceUntilIdle()
        val order = assertIs<PatchValue.Some<List<KomgaSeriesId>>>(
            (saved.single() as KomgaCollectionUpdateRequest).seriesIds
        )
        assertEquals(listOf("s11") + List(11) { "s$it" }, order.value.map { it.value })

        series = series.filterNot { it.id.value == "s10" }
        events.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId("s10"), l1))
        advanceUntilIdle()
        assertEquals(11 to 0, page.series.size to page.selectedSeries.size)
        page.onCollectionDelete()
        advanceUntilIdle()
        assertEquals("deleted c", saved.last())
    }

    // ------------------------------------------------------------------------------------ a book's, a one-shot's
    @Test
    fun `a book's page shows it, its library, and what changes`() = runTest {
        start()
        val page = fresh {
            BookViewModel(
                null, KomgaBookId("b3"), bookApi, notifications, events, libraries, null, settings.repo, readListApi
            )
        }
        page.initialize()
        page.refreshIsLocalCopy()
        assertEquals("b3" to "l1", page.book.value?.id?.value to page.library?.id?.value)
        assertEquals(true, page.isLocalCopy.value)

        books = books.map { if (it.id.value == "b3") TestData.book("b3", progress = 4 to TestData.DATE) else it }
        events.emit(KomgaEvent.BookChanged(KomgaBookId("b4"), KomgaSeriesId("s1"), l1))
        advanceUntilIdle()
        assertNull(page.book.value?.readProgress, "another book's change is not this one's")
        events.emit(KomgaEvent.BookChanged(KomgaBookId("b3"), KomgaSeriesId("s1"), l1))
        advanceUntilIdle()
        assertEquals(4, page.book.value?.readProgress?.page)
    }

    @Test
    fun `a one-shot's page finds its book, and says when the library is gone`() = runTest {
        start()
        fun page() = fresh {
            OneshotViewModel(
                null, null, KomgaSeriesId("s1"), seriesApi, bookApi, events, notifications, libraries, null,
                settings.repo, readListApi, collectionApi,
            )
        }
        val page = page()
        page.initialize()
        assertIs<LoadState.Success<Unit>>(page.state.value)
        assertEquals("s1" to "b0", page.series.value?.id?.value to page.book.value?.id?.value)
        assertEquals("l1", page.library.value?.id?.value)

        books = listOf(TestData.book("b0", progress = 2 to TestData.DATE))
        events.emit(KomgaEvent.BookChanged(KomgaBookId("b0"), KomgaSeriesId("s1"), l1))
        advanceUntilIdle()
        assertEquals(2, page.book.value?.readProgress?.page)

        libraries.value = emptyList()
        assertIs<LoadState.Error>(page().also { it.initialize() }.state.value)
    }
}
