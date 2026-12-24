// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.ui.LoadState
import snd.komelia.ui.collection.CollectionViewModel
import snd.komelia.ui.common.inNewOrder
import snd.komelia.ui.fake
import snd.komelia.ui.readlist.ReadListViewModel
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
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
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

/** Dragging a collection's series or a read list's books into another order never takes one out of it. */
@OptIn(ExperimentalCoroutinesApi::class)
class NewOrderTest {
    private val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 10)
    private val notifications = AppNotifications()
    private val at = Instant.parse(TestData.DATE)

    private fun TestScope.start() = Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private fun request(args: Array<Any?>) = args.filterIsInstance<KomgaPageRequest>().single()

    @Test
    fun `those shown take each other's places, the others keep theirs`() {
        val all = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("c", "a", "b", "d", "e"), all.inNewOrder(listOf("c", "a", "b")))
        assertEquals(listOf("e", "b", "c", "d", "a"), all.inNewOrder(listOf("e", "c", "a")))
        assertEquals(all, all.inNewOrder(emptyList()))
        assertEquals(listOf("b", "a", "c", "d", "e"), all.inNewOrder(listOf("gone", "b", "a", "b")))
        assertEquals(emptyList(), emptyList<String>().inNewOrder(listOf("a")))
    }

    /** With unavailable books hidden: the server knows of more than it is asked to list. */
    @Test
    fun `an unavailable series that isn't shown stays in the collection`() = runTest {
        start()
        val saved = mutableListOf<List<String>>()
        val api = fake<KomgaCollectionsApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getOne" -> suspending(args) {
                    val ids = listOf("s1", "gone", "s2", "s3").map { KomgaSeriesId(it) }
                    KomgaCollection(KomgaCollectionId("c"), "C", true, ids, at, at, false)
                }

                "getSeriesForCollection" ->
                    suspending(args) { TestData.page(listOf("s1", "s2", "s3").map { TestData.series(it) }) }

                "updateOne" -> {
                    val ids = (args[1] as KomgaCollectionUpdateRequest).seriesIds
                    saved += (ids as PatchValue.Some<List<KomgaSeriesId>>).value.map { it.value }
                    Unit
                }

                else -> error("unexpected ${method.name}")
            }
        }
        val model = fresh {
            CollectionViewModel(KomgaCollectionId("c"), api, notifications, fake(), events, null, flowOf(100.dp))
        }
        model.initialize()
        runCurrent()
        assertEquals(emptyList(), saved, "opening it saves nothing")
        model.onSeriesReorderDragStateChange(false)
        runCurrent()
        assertEquals(emptyList(), saved, "nothing was dragged")

        model.onSeriesReorderDragStateChange(true)
        model.onSeriesReorder(2, 0)
        model.onSeriesReorderDragStateChange(false)
        runCurrent()
        assertEquals(listOf(listOf("s3", "gone", "s1", "s2")), saved)
    }

    @Test
    fun `a read list that couldn't be opened opens once the server is back`() = runTest {
        start()
        var down = true
        val api = fake<KomgaReadListApi> { method, args ->
            suspending(args) {
                if (down) error("server error")
                if (method.name.startsWith("getOne"))
                    KomgaReadList(KomgaReadListId("r"), "R", "", true, listOf(KomgaBookId("b1")), at, at, false)
                else TestData.page(listOf(TestData.book("b1")))
            }
        }
        val model = fresh {
            ReadListViewModel(KomgaReadListId("r"), api, fake(), null, notifications, events, flowOf(100.dp))
        }
        model.initialize()
        runCurrent()
        assertIs<LoadState.Error>(model.state.value)

        down = false
        model.reload()
        runCurrent()
        assertIs<LoadState.Success<Unit>>(model.state.value)
        assertEquals(listOf("b1"), model.books.map { it.id.value })
    }

    @Test
    fun `a page that comes late doesn't take the rest out of a collection`() = runTest {
        start()
        val all = (1..5).map { TestData.series("s$it") }
        var late: CompletableDeferred<Unit>? = null
        val saved = mutableListOf<List<String>>()
        val api = fake<KomgaCollectionsApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getOne" -> suspending(args) {
                    KomgaCollection(KomgaCollectionId("c"), "C", true, all.map { it.id }, at, at, false)
                }

                "getSeriesForCollection" -> suspending(args) {
                    if (request(args).unpaged == true) TestData.page(all)
                    else {
                        late?.await()
                        TestData.page(all.take(2), total = all.size)
                    }
                }

                "updateOne" -> {
                    val ids = (args[1] as KomgaCollectionUpdateRequest).seriesIds
                    saved += (ids as PatchValue.Some<List<KomgaSeriesId>>).value.map { it.value }
                    Unit
                }

                else -> error("unexpected ${method.name}")
            }
        }
        val model = fresh {
            CollectionViewModel(
                KomgaCollectionId("c"), api, notifications, fake(), events, null, flowOf(100.dp),
            )
        }
        model.initialize()
        runCurrent()
        saved.clear()

        // something changed on the server: the page is asked for again, and the answer takes its time
        late = CompletableDeferred()
        events.emit(KomgaEvent.SeriesChanged(KomgaSeriesId("s1"), KomgaLibraryId("l1")))
        runCurrent()
        model.setEditMode(true)
        runCurrent()
        assertEquals(5, model.series.size)
        late.complete(Unit)
        runCurrent()

        model.onSeriesReorderDragStateChange(true)
        model.onSeriesReorder(0, 1)
        model.onSeriesReorderDragStateChange(false)
        runCurrent()

        assertEquals(listOf(listOf("s2", "s1", "s3", "s4", "s5")), saved)
    }

    @Test
    fun `a page that comes late doesn't take the rest out of a read list`() = runTest {
        start()
        val all = (1..5).map { TestData.book("b$it") }
        var late: CompletableDeferred<Unit>? = null
        val saved = mutableListOf<List<String>>()
        val api = fake<KomgaReadListApi> { method, args ->
            when (method.name.substringBefore('-')) {
                "getOne" -> suspending(args) {
                    KomgaReadList(KomgaReadListId("r"), "R", "", true, all.map { it.id }, at, at, false)
                }

                "getBooksForReadList" -> suspending(args) {
                    if (request(args).unpaged == true) TestData.page(all)
                    else {
                        late?.await()
                        TestData.page(all.take(2), total = all.size)
                    }
                }

                "updateOne" -> {
                    val ids = (args[1] as KomgaReadListUpdateRequest).bookIds
                    saved += (ids as PatchValue.Some<List<KomgaBookId>>).value.map { it.value }
                    Unit
                }

                else -> error("unexpected ${method.name}")
            }
        }
        val model = fresh {
            ReadListViewModel(KomgaReadListId("r"), api, fake(), null, notifications, events, flowOf(100.dp))
        }
        model.initialize()
        runCurrent()
        saved.clear()

        late = CompletableDeferred()
        model.reload()
        runCurrent()
        model.setEditMode(true)
        runCurrent()
        assertEquals(5, model.books.size)
        late.complete(Unit)
        runCurrent()

        model.onSeriesReorderDragStateChange(true)
        model.onBookReorder(0, 1)
        model.onSeriesReorderDragStateChange(false)
        runCurrent()

        assertEquals(listOf(listOf("b2", "b1", "b3", "b4", "b5")), saved)
    }
}
