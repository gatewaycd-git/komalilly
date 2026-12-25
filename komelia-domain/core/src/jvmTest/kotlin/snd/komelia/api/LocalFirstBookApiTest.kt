// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import java.io.IOException
import kotlinx.coroutines.test.testTimeSource
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookPage
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Progression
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

    private companion object {
        private const val DATE = "2026-12-12T12:00:00Z"

        val aBook = KomeliaBook(
            Json { ignoreUnknownKeys = true }.decodeFromString<KomgaBook>(
                """
                {"id":"book","seriesId":"s","seriesTitle":"s","libraryId":"l","name":"book","url":"/book.cbz","number":1,
                "created":"$DATE","lastModified":"$DATE","fileLastModified":"$DATE","sizeBytes":1,"size":"1 B",
                "media":{"status":"READY","mediaType":"application/zip","pagesCount":10,"comment":"",
                "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"DIVINA"},
                "metadata":{"title":"book","titleLock":false,"summary":"","summaryLock":false,"number":"1",
                "numberLock":false,"numberSort":1,"numberSortLock":false,"releaseDate":null,
                "releaseDateLock":false,"authors":[],"authorsLock":false,"tags":[],"tagsLock":false,"isbn":"",
                "isbnLock":false,"links":[],"linksLock":false,"created":"$DATE","lastModified":"$DATE"},
                "readProgress":null,"deleted":false,"fileHash":"","oneshot":false}
                """
            ),
            localFileLastModified = null,
            remoteFileUnavailable = false,
        )
    }

    /** A book api that records the calls it gets and answers page requests with its own name. */
    private class FakeBookApi(private val name: String) {
        val calls = mutableListOf<String>()
        var failWith: Throwable? = null
        var contentLocal = true

        /** It takes the call and never answers. */
        var hangs = false
        private val neverAnswer: suspend () -> Any? = { awaitCancellation() }

        /** As the network's errors come: later. (A proxy can't throw them itself, they are checked exceptions.) */
        private val failLater: suspend () -> Any? = { yield(); throw checkNotNull(failWith) }

        val api = Proxy.newProxyInstance(
            KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java)
        ) { _, method, args ->
            // value-class parameters add a "-hash" suffix to the JVM method name
            when (val call = method.name.substringBefore('-')) {
                "toString" -> name
                "hashCode" -> 0
                "equals" -> false
                else -> {
                    calls += call
                    failWith?.let { if (it !is IOException) throw it }
                    if (hangs || failWith != null) @Suppress("UNCHECKED_CAST") {
                        ((if (hangs) neverAnswer else failLater) as (Any?) -> Any?)(args.last())
                    } else when (call) {
                        "getBookPages" -> emptyList<KomgaBookPage>()
                        "getPage", "getPageThumbnail", "getBookEpubResource" -> name.encodeToByteArray()
                        "isContentLocal" -> contentLocal
                        "getOne" -> aBook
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

        override suspend fun saveFileHash(book: OfflineBook, hash: String) = unused()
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
        override suspend fun findLibrariesWithDownloads(): Set<KomgaLibraryId> = unused()
        override suspend fun countDownloadedBySeries(
            exceptLibraries: Collection<KomgaLibraryId>,
        ): Map<KomgaSeriesId, Int> = unused()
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
    fun downloadKomgaMarksUnavailableReadsTheDeviceFile() {
        // Komga's "Unavailable": its file is gone, so the downloaded one is read even without "prefer downloaded"
        preferLocal.value = false
        downloaded(deleted = true)
        assertEquals("local", pageSource())
    }

    @Test
    fun downloadGoneFromTheServerTakesItsDetailsFromTheDevice() = runBlocking {
        downloaded(remoteUnavailable = true)
        api.getOne(bookId)
        assertEquals(listOf("getOne"), local.calls)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun downloadGoneFromTheServerKeepsProgressOffTheServer() = runBlocking {
        downloaded(remoteUnavailable = true)
        api.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 2))
        api.deleteReadProgress(bookId)
        assertTrue(remote.calls.isEmpty())
    }

    @Test
    fun bookStillOnTheServerTakesItsDetailsFromThere() = runBlocking {
        downloaded()
        api.getOne(bookId)
        assertEquals(listOf("getOne"), remote.calls)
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

    // upstream #124: progress made online reaches the device's copy of a kept book
    private class RecordingMirror : ProgressMirror {
        val calls = mutableListOf<String>()
        override suspend fun marked(
            bookId: KomgaBookId,
            request: KomgaBookReadProgressUpdateRequest,
            isOnKomga: Boolean,
        ) {
            calls += "marked ${bookId.value} page=${request.page} completed=${request.completed} onKomga=$isOnKomga"
        }
        override suspend fun progression(bookId: KomgaBookId, progression: R2Progression, isOnKomga: Boolean) {
            calls += "progression ${bookId.value} onKomga=$isOnKomga"
        }
        override suspend fun deleted(bookId: KomgaBookId) {
            calls += "deleted ${bookId.value}"
        }
    }

    private val mirror = RecordingMirror()
    private val mirroring = LocalFirstBookApi(remote.api, local.api, offlineBooks, preferLocal, notifications, mirror)

    @Test
    fun progressOfAKeptBookAlsoReachesTheDevice() = runBlocking {
        downloaded()
        mirroring.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7))
        mirroring.deleteReadProgress(bookId)

        assertEquals(listOf("markReadProgress", "deleteReadProgress"), remote.calls)
        assertEquals(listOf("marked book page=7 completed=null onKomga=true", "deleted book"), mirror.calls)
    }

    /** Kept on the device only, it isn't taken for Komga's. */
    @Test
    fun progressOfABookGoneFromKomgaIsTheDevicesOwn() = runBlocking {
        downloaded(remoteUnavailable = true)
        mirroring.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7))

        assertEquals(emptyList(), remote.calls)
        assertEquals(listOf("marked book page=7 completed=null onKomga=false"), mirror.calls)
    }

    // 25 Dec: a server that takes the call and doesn't answer
    private fun TestScope.withPatience() = LocalFirstBookApi(
        remote.api, local.api, offlineBooks, preferLocal, notifications, mirror, time = testTimeSource,
    )

    @Test
    fun aKeptBookDoesntWaitLongForAServerThatHangs() = runTest {
        downloaded()
        remote.hangs = true
        val api = withPatience()

        api.getOne(bookId)
        assertEquals(listOf("getOne"), local.calls)
        assertEquals(5.seconds, currentTime.milliseconds)

        // nor again a moment later, and the reader is told once that the place is the device's
        api.getReadiumProgression(bookId)
        api.getReadiumProgression(bookId)
        assertEquals(5.seconds, currentTime.milliseconds)
        assertEquals(listOf("getOne"), remote.calls)
        assertEquals(1, notifications.getNotifications().first().size)
    }

    @Test
    fun theServerIsAskedAgainAfterAWhile() = runTest {
        downloaded()
        remote.hangs = true
        val api = withPatience()
        api.getOne(bookId)
        remote.hangs = false
        delay(21.seconds)

        api.getOne(bookId)
        assertEquals(listOf("getOne", "getOne"), remote.calls)
        assertEquals(listOf("getOne"), local.calls)
    }

    /** It is sent from there with the next sync, which looks for what Komga doesn't have. */
    @Test
    fun progressAServerDoesntTakeInTimeIsKeptOnTheDevice() = runTest {
        downloaded()
        remote.hangs = true
        withPatience().markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7))
        assertEquals(listOf("marked book page=7 completed=null onKomga=false"), mirror.calls)
    }

    @Test
    fun aKeptBookGoesOnWhenTheServerCantBeReached() = runTest {
        downloaded()
        remote.failWith = java.net.ConnectException("refused")
        val api = withPatience()
        api.getOne(bookId)
        api.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7))
        assertEquals(listOf("getOne"), local.calls)
        assertEquals(listOf("marked book page=7 completed=null onKomga=false"), mirror.calls)
    }

    /** The device has nothing better to offer. */
    @Test
    fun aBookNotOnTheDeviceWaitsForTheServer() = runTest {
        remote.hangs = true
        val api = withPatience()
        assertNull(withTimeoutOrNull(29.seconds) { api.getOne(bookId) })
        assertTrue(local.calls.isEmpty())
    }

    @Test
    fun aBookIsOnlyMarkedUnreadWhereKomgaTakesIt() = runTest {
        downloaded()
        remote.failWith = java.net.ConnectException("refused")
        assertFailsWith<java.net.ConnectException> { withPatience().deleteReadProgress(bookId) }
        assertTrue(mirror.calls.isEmpty())
    }

    @Test
    fun progressOfABookNotOnTheDeviceOnlyGoesToKomga() = runBlocking {
        mirroring.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7))

        assertEquals(listOf("markReadProgress"), remote.calls)
        assertEquals(emptyList(), mirror.calls)
    }

    @Test
    fun progressKomgaRefusedIsNotKeptOnTheDevice() {
        downloaded()
        remote.failWith = IllegalStateException("server error")

        assertFailsWith<IllegalStateException> {
            runBlocking { mirroring.markReadProgress(bookId, KomgaBookReadProgressUpdateRequest(page = 7)) }
        }
        assertEquals(emptyList(), mirror.calls)
    }
}
