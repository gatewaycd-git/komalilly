// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId
import java.io.File
import java.lang.reflect.Proxy
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * "Prefer downloaded copies": which source a book's pages come from, and the fall-back to the server when the
 * downloaded copy can't be read.
 */
class LocalFirstBookApiTest {

    /** A book api that records the calls it gets and answers page requests with its own name. */
    private class FakeBookApi(private val name: String) {
        val calls = mutableListOf<String>()
        var failWith: Throwable? = null
        var contentLocal = true

        val api = Proxy.newProxyInstance(
            KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java)
        ) { _, method, _ ->
            // value-class parameters add a "-hash" suffix to the JVM method name
            when (val call = method.name.substringBefore('-')) {
                "toString" -> name
                "hashCode" -> 0
                "equals" -> false
                else -> {
                    calls += call
                    failWith?.let { throw it }
                    when (call) {
                        "getBookPages" -> emptyList<KomgaBookPage>()
                        "getPage", "getPageThumbnail", "getBookEpubResource" -> name.encodeToByteArray()
                        "isContentLocal" -> contentLocal
                        else -> null
                    }
                }
            }
        } as KomgaBookApi
    }

    private class FakeOfflineBooks : OfflineBookRepository {
        val books = mutableMapOf<KomgaBookId, OfflineBook>()
        var failWith: Exception? = null

        override suspend fun find(id: KomgaBookId): OfflineBook? {
            failWith?.let { throw it }
            return books[id]
        }

        override suspend fun save(book: OfflineBook) = unused()
        override suspend fun exists(id: KomgaBookId): Boolean = unused()
        override suspend fun findIn(ids: Collection<KomgaBookId>): List<OfflineBook> = unused()
        override suspend fun findFirstIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId? = unused()
        override suspend fun findLastIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId? = unused()
        override suspend fun findFirstUnreadIdInSeriesOrNull(
            seriesId: KomgaSeriesId,
            userId: KomgaUserId
        ): KomgaBookId? =
            unused()

        override suspend fun findAllBySeriesIds(seriesIds: List<KomgaSeriesId>): List<OfflineBook> = unused()
        override suspend fun findAllIdsBySeriesId(seriesId: KomgaSeriesId): List<KomgaBookId> = unused()
        override suspend fun findAllIdsByLibraryId(libraryId: KomgaLibraryId): List<KomgaBookId> = unused()
        override suspend fun get(id: KomgaBookId): OfflineBook = unused()
        override suspend fun findAll(id: KomgaSeriesId): List<OfflineBook> = unused()
        override suspend fun findAllNotDeleted(id: KomgaSeriesId): List<OfflineBook> = unused()
        override suspend fun findAllDownloaded(): List<OfflineBook> = unused()
        override suspend fun delete(id: KomgaBookId) = unused()
        override suspend fun delete(ids: Collection<KomgaBookId>) = unused()
        private fun unused(): Nothing = error("not used by LocalFirstBookApi")
    }

    private val bookId = KomgaBookId("book")
    private val remote = FakeBookApi("remote")
    private val local = FakeBookApi("local")
    private val offlineBooks = FakeOfflineBooks()
    private val preferLocal = MutableStateFlow(true)
    private val notifications = AppNotifications()
    private val api = LocalFirstBookApi(remote.api, local.api, offlineBooks, preferLocal, notifications)

    private fun downloaded(
        fileDownloaded: Boolean = true,
        deleted: Boolean = false,
        remoteUnavailable: Boolean = false,
    ) {
        val epoch = Instant.fromEpochMilliseconds(0)
        offlineBooks.books[bookId] = OfflineBook(
            id = bookId,
            seriesId = KomgaSeriesId("series"),
            libraryId = KomgaLibraryId("library"),
            name = "Book",
            number = 1,
            deleted = deleted,
            fileHash = "",
            oneshot = false,
            url = "/books/book.cbz",
            size = "1 MB",
            sizeBytes = 1,
            created = epoch,
            lastModified = epoch,
            remoteFileLastModified = epoch,
            localFileLastModified = epoch,
            remoteUnavailable = remoteUnavailable,
            fileDownloadPath = PlatformFile(File("book.cbz")),
            fileDownloaded = fileDownloaded,
        )
    }

    private fun pageSource(): String = runBlocking { String(api.getPage(bookId, 1)) }
    private fun notificationCount(): Int = runBlocking { notifications.getNotifications().first().size }

    @Test
    fun bookThatWasNeverDownloadedStreamsFromTheServer() {
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun downloadedBookIsReadFromTheDeviceWhenPreferred() {
        downloaded()
        assertEquals("local", pageSource())
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun downloadedBookStreamsWhenThePreferenceIsOff() {
        downloaded()
        preferLocal.value = false
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun thePreferenceAppliesAsSoonAsItChanges() {
        downloaded()
        preferLocal.value = false
        assertEquals("remote", pageSource())
        preferLocal.value = true
        assertEquals("local", pageSource())
    }

    @Test
    fun bookGoneFromTheServerIsReadFromTheDeviceEvenWhenNotPreferred() {
        downloaded(remoteUnavailable = true)
        preferLocal.value = false
        assertEquals("local", pageSource())
    }

    @Test
    fun metadataOnlyEntryStreamsFromTheServer() {
        downloaded(fileDownloaded = false, remoteUnavailable = true)
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun deletedDownloadStreamsFromTheServer() {
        downloaded(deleted = true)
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun everyContentCallUsesTheDownloadedCopy() = runBlocking {
        downloaded()
        api.getBookPages(bookId)
        assertEquals("local", String(api.getPage(bookId, 1)))
        assertEquals("local", String(api.getPageThumbnail(bookId, 1)))
        assertEquals("local", String(api.getBookEpubResource(bookId, "chapter.xhtml")))
        assertEquals(listOf("getBookPages", "getPage", "getPageThumbnail", "getBookEpubResource"), local.calls)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun readProgressAlwaysGoesToTheServer() = runBlocking {
        downloaded()
        api.deleteReadProgress(bookId)
        api.getReadiumProgression(bookId)
        assertEquals(listOf("deleteReadProgress", "getReadiumProgression"), remote.calls)
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun unreadableDownloadFallsBackToTheServerAndTellsTheUserOnce() {
        downloaded()
        local.failWith = IllegalStateException("corrupt archive")

        assertEquals("remote", pageSource())
        assertEquals(1, notificationCount())

        // the rest of the session streams without trying the broken copy again
        local.calls.clear()
        assertEquals("remote", pageSource())
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty(), "the unreadable copy was tried again: ${local.calls}")
        assertEquals(1, notificationCount())
    }

    @Test
    fun errorsFromTheExtractorAlsoFallBack() {
        downloaded()
        local.failWith = NoClassDefFoundError("no decoder for this format")
        assertEquals("remote", pageSource())
    }

    @Test
    fun cancellationIsNotTreatedAsAnUnreadableCopy() {
        downloaded()
        local.failWith = CancellationException("page left")
        assertFailsWith<CancellationException> { pageSource() }
        assertTrue(remote.calls.isEmpty())
        assertEquals(0, notificationCount())

        local.failWith = null
        assertEquals("local", pageSource())
    }

    @Test
    fun failingDownloadsDatabaseFallsBackToTheServer() {
        downloaded()
        offlineBooks.failWith = IllegalStateException("database is locked")
        assertEquals("remote", pageSource())
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun contentIsLocalOnlyWhenTheDownloadedCopyIsUsedAndReadable() = runBlocking {
        assertFalse(api.isContentLocal(bookId), "not downloaded")

        downloaded()
        assertTrue(api.isContentLocal(bookId))

        local.contentLocal = false
        assertFalse(api.isContentLocal(bookId), "this platform can't read the format")
        local.contentLocal = true

        preferLocal.value = false
        assertFalse(api.isContentLocal(bookId), "preference off: the book streams")
        preferLocal.value = true

        local.failWith = IllegalStateException("corrupt archive")
        api.getPage(bookId, 1)
        local.failWith = null
        assertFalse(api.isContentLocal(bookId), "the copy turned out unreadable")
    }
}
