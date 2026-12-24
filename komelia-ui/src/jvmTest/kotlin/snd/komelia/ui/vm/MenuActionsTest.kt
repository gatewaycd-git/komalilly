// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_edit
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komelia.offline.tasks.repository.OfflineTasksRepository
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.common.menus.bulk.BookBulkActions
import snd.komelia.ui.common.menus.bulk.BookBulkActionsState
import snd.komelia.ui.common.menus.bulk.CollectionBulkActions
import snd.komelia.ui.common.menus.bulk.ReadListBulkActions
import snd.komelia.ui.common.menus.bulk.SeriesBulkActions
import snd.komelia.ui.common.menus.bulk.SeriesBulkActionsState
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.PatchValue
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * The menus of a book, a series and a library, and the bar shown when several are chosen: each entry does what it
 * says, to what it was opened for and nothing else. "Delete" and "Delete downloaded" above all: one is the server's
 * files, the other the copies on this device.
 */
class MenuActionsTest {
    private val done = mutableListOf<String>()
    private val notifications = AppNotifications()
    private var fails = false

    /** Notes down each call as "name id". */
    private inline fun <reified T> server(crossinline answer: (String) -> Any? = { }): T = fake { method, args ->
        suspending(args) {
            if (fails) throw IOException("no server")
            val name = method.name.substringBefore('-')
            done += "$name ${args.dropLast(1).joinToString(" ")}"
            answer(name)
        }
    }

    /** What is queued for the device, as "DeleteBook b1". */
    private val tasks = OfflineTaskEmitter(
        fake<OfflineTasksRepository> { _, args ->
            suspending(args) {
                (args[0] as? TaskEntry)?.let { done += "queued ${it.task}" }
                Unit
            }
        },
        MutableSharedFlow(extraBufferCapacity = 20),
    )

    private val book = TestData.book("b1")
    private val series = TestData.series("s1")
    private val library = TestData.library("l1")

    private fun TestScope.does(act: () -> Unit): String {
        done.clear()
        act()
        advanceUntilIdle()
        return done.joinToString("; ")
    }

    @Test
    fun `a book's menu`() = runTest {
        val menu = BookMenuActions(server<KomgaBookApi>(), notifications, this, tasks)
        assertEquals("analyze b1", does { menu.analyze(book) })
        assertEquals("refreshMetadata b1", does { menu.refreshMetadata(book) })
        assertEquals(true, does { menu.markAsRead(book) }.let { "markReadProgress b1" in it && "completed=true" in it })
        assertEquals("deleteReadProgress b1", does { menu.markAsUnread(book) })
        assertEquals("deleteBook b1", does { menu.delete(book) })
        assertEquals("queued DownloadBook(bookId=b1)", does { menu.download(book) })
        assertEquals("queued DeleteBook(bookId=b1)", does { menu.deleteDownloaded(book) })
    }

    @Test
    fun `a series' menu`() = runTest {
        val books = listOf(book, TestData.book("here", downloaded = true), TestData.book("b3"))
        val bookApi = server<KomgaBookApi> { TestData.page(books) }
        val menu = SeriesMenuActions(server<KomgaSeriesApi>(), notifications, tasks, this, bookApi)
        assertEquals("analyze s1", does { menu.analyze(series) })
        assertEquals("refreshMetadata s1", does { menu.refreshMetadata(series) })
        assertEquals("markAsRead s1", does { menu.markAsRead(series) })
        assertEquals("markAsUnread s1", does { menu.markAsUnread(series) })
        assertEquals("delete s1", does { menu.delete(series) })
        assertEquals("queued DownloadSeries(seriesId=s1)", does { menu.download(series) })
        assertEquals("queued DeleteSeries(seriesId=s1)", does { menu.deleteDownloaded(series) })
        assertEquals(
            listOf("queued DownloadBook(bookId=b1)", "queued DownloadBook(bookId=b3)"),
            does { checkNotNull(menu.downloadUnread)(series) }.split("; ").drop(1), "not the one that is here",
        )
        assertNull(SeriesMenuActions(server<KomgaSeriesApi>(), notifications, null, this).downloadUnread)
    }

    @Test
    fun `a library's menu`() = runTest {
        val menu = LibraryMenuActions(server<KomgaLibraryApi>(), notifications, tasks, this)
        assertEquals("scan l1 false", does { menu.scan(library) })
        assertEquals("scan l1 true", does { menu.deepScan(library) })
        assertEquals("analyze l1", does { menu.analyze(library) })
        assertEquals("refreshMetadata l1", does { menu.refresh(library) })
        assertEquals("emptyTrash l1", does { menu.emptyTrash(library) })
        assertEquals("deleteOne l1", does { menu.delete(library) })
        assertEquals("queued DeleteLibrary(libraryId=l1)", does { menu.deleteOffline(library) })
    }

    @Test
    fun `several books at once`() = runTest {
        val bar = BookBulkActions(server<KomgaBookApi>(), tasks, notifications)
        val gone = book.copy(deleted = true)
        val two = listOf(gone, TestData.book("b2"))
        suspend fun does(act: suspend () -> Unit): String {
            done.clear()
            act()
            return done.joinToString("; ")
        }
        assertEquals("deleteReadProgress b1; deleteReadProgress b2", does { bar.markAsUnread(two) })
        assertEquals(2, does { bar.markAsRead(two) }.split("completed=true").size - 1)
        assertEquals("deleteBook b1; deleteBook b2", does { bar.delete(two) })
        assertEquals("queued DownloadBook(bookId=b2)", does { bar.download(two) }, "the server has no file for b1")
        assertEquals("queued DeleteBook(bookId=b1); queued DeleteBook(bookId=b2)", does { bar.deleteDownloaded(two) })
    }

    /** Hidden by default for what is on Komga: "Edit" for several was still there. */
    @Test
    fun `several can be edited only where one can`() = runTest {
        fun entries(canEdit: Boolean) = listOf(
            BookBulkActionsState(
                listOf(book), BookBulkActions(server<KomgaBookApi>(), tasks, notifications), isOffline = false,
                isAdmin = true, canEdit = canEdit, offlineAvailable = true, coroutineScope = this,
            ).buttons,
            SeriesBulkActionsState(
                listOf(series), SeriesBulkActions({}, {}, {}, {}, {}, {}), this,
                isOffline = false, isKomfEnabled = false, isAdmin = true, canEdit = canEdit, offlineAvailable = true,
            ).buttons,
        ).map { bar -> bar.map { it.description }.count { it == Res.string.book_edit || it == Res.string.series_edit } }
        assertEquals(listOf(0, 0), entries(canEdit = false))
        assertEquals(listOf(1, 1), entries(canEdit = true))
    }

    @Test
    fun `taking some out of a list keeps the others, in their order`() = runTest {
        val date = Instant.parse(TestData.DATE)
        val saved = mutableListOf<Any?>()
        val inList = List(4) { TestData.book("b$it") }
        val all = List(4) { TestData.series("s$it") }
        val list = KomgaReadList(KomgaReadListId("r"), "Read", "", true, inList.map { it.id }, date, date, false)
        val collection = KomgaCollection(KomgaCollectionId("c"), "C", true, all.map { it.id }, date, date, false)
        ReadListBulkActions(
            fake<KomgaReadListApi> { _, args -> suspending(args) { saved += args[1] } }, notifications,
        ).removeFromReadList(list, listOf(inList[1]))
        CollectionBulkActions(
            fake<KomgaCollectionsApi> { _, args -> suspending(args) { saved += args[1] } }, notifications,
        ).removeFromCollection(collection, listOf(all[0], all[3]))

        val books = (saved[0] as KomgaReadListUpdateRequest).bookIds as PatchValue.Some
        assertEquals(listOf("b0", "b2", "b3"), books.value.map { it.value })
        val inCollection = (saved[1] as KomgaCollectionUpdateRequest).seriesIds as PatchValue.Some
        assertEquals(listOf("s1", "s2"), inCollection.value.map { it.value })
    }

    @Test
    fun `a server that doesn't answer is said, and closes nothing`() = runTest {
        fails = true
        BookMenuActions(server<KomgaBookApi>(), notifications, this, tasks).delete(book)
        SeriesMenuActions(server<KomgaSeriesApi>(), notifications, tasks, this).markAsRead(series)
        LibraryMenuActions(server<KomgaLibraryApi>(), notifications, tasks, this).scan(library)
        BookBulkActions(server<KomgaBookApi>(), tasks, notifications).markAsRead(listOf(book))
        advanceUntilIdle()
        val said = notifications.getNotifications().first()
        assertEquals(true, said.isNotEmpty() && said.all { it is AppNotification.Error }, "$said")
    }
}
