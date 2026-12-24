// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.sync.ServerClocks
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.user.KomgaUser
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * fork (19 Dec, the user: integration tests against a real Komga): the app's offline side, as the desktop app puts it
 * together, against a real Komga through a [FaultProxy] that fails the way networks do. The fake Komga answers as
 * these tests' authors think Komga does; this one answers as Komga does. Runs only with a test server given, as
 * KOMGA_LIVE_HOST (such as http://127.0.0.1:25601), KOMGA_LIVE_USER and KOMGA_LIVE_PASSWORD; never on anyone's own
 * server, as it changes the reading progress of one book (and puts it back).
 */
class LiveKomgaTest {
    private val host = System.getenv("KOMGA_LIVE_HOST")?.trimEnd('/')
    private val user = System.getenv("KOMGA_LIVE_USER")
    private val password = System.getenv("KOMGA_LIVE_PASSWORD")
    private val given = (host != null && user != null && password != null)
        .also { if (!it) println("LiveKomgaTest: no test server given (KOMGA_LIVE_HOST), nothing asked") }

    private val basic = "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())
    private val proxy: FaultProxy? = if (given) URI(host!!).let { FaultProxy(it.host, it.port) } else null
    private val env: OfflineTestEnvironment? = proxy?.let {
        // the server's path too: a Komga on a sub-path behind a reverse proxy (work/komga-proxy)
        OfflineTestEnvironment(
            address = it.url + URI(host!!).path,
            authorization = basic,
            socketTimeoutMillis = SOCKET_TIMEOUT,
        )
    }
    private val restore = mutableListOf<() -> Unit>()

    @AfterTest
    fun cleanup() {
        restore.forEach { runCatching(it) }
        env?.close()
        proxy?.close()
    }

    private val http = HttpClient.newHttpClient()

    /** Asks the server directly, not through the proxy or the app. */
    private fun ask(path: String, method: String = "GET", body: String? = null): HttpResponse<ByteArray> {
        val request = HttpRequest.newBuilder(URI("$host$path")).header("Authorization", basic)
            .method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
            .apply { if (body != null) header("Content-Type", "application/json") }
            .build()
        return http.send(request, HttpResponse.BodyHandlers.ofByteArray())
    }

    private fun json(path: String): JsonObject = Json.parseToJsonElement(String(ask(path).body())).jsonObject

    private class Book(val id: String, val pages: Int, val file: ByteArray)

    /** A real book the server has read, with a few pages; the same one each time. */
    private fun aBook(): Book {
        val books = json("/api/v1/books?size=100&sort=name,asc")["content"]!!.jsonArray.map { it.jsonObject }
        val book = books.first { b ->
            val media = b["media"]!!.jsonObject
            media["status"]!!.jsonPrimitive.content == "READY" && media["pagesCount"]!!.jsonPrimitive.int >= 3 &&
                b["sizeBytes"]!!.jsonPrimitive.int >= SMALLEST
        }
        val id = book["id"]!!.jsonPrimitive.content
        val pages = book["media"]!!.jsonObject["pagesCount"]!!.jsonPrimitive.int
        return Book(id, pages, ask("/api/v1/books/$id/file").body())
    }

    private suspend fun download(book: Book): DownloadEvent =
        withTimeout(DOWNLOAD_LIMIT) { env!!.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last() }

    private suspend fun stored(book: Book) = env!!.repositories.bookRepository.find(KomgaBookId(book.id))

    @Test
    fun aRealBookDownloadsWholeAndReadsOffline() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()

        assertIs<DownloadEvent.BookDownloadCompleted>(download(book))

        val file = env!!.downloadedFiles().single()
        assertTrue(env.downloads.resolve(file).readBytes().contentEquals(book.file), "the file on disk is Komga's")
        val offlineBooks = env.offline.komgaApi.bookApi
        assertEquals(book.pages, offlineBooks.getBookPages(KomgaBookId(book.id)).size)
        assertTrue(offlineBooks.getPage(KomgaBookId(book.id), 1).isNotEmpty(), "page 1 reads offline")
    }

    @Test
    fun aFileCutHalfwayLeavesNothingAndTheNextTryWorks() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        proxy!!.fault = FaultProxy.Fault.Cut("/books/${book.id}/file", afterBytes = book.file.size / 2L)

        assertIs<DownloadEvent.BookDownloadError>(download(book))
        assertEquals(emptyList(), env!!.downloadedFiles(), "a partial file was left on disk")
        assertNull(stored(book)?.takeIf { it.fileDownloaded }, "the book must not be listed as downloaded")

        assertIs<DownloadEvent.BookDownloadCompleted>(download(book))
        assertTrue(env.downloads.resolve(env.downloadedFiles().single()).readBytes().contentEquals(book.file))
    }

    @Test
    fun aFileThatStopsComingEndsInAnErrorAndLeavesNothing() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        proxy!!.fault = FaultProxy.Fault.Stall("/books/${book.id}/file", afterBytes = book.file.size / 2L)

        // the client's own timeout ends it, as the app's does after 30 s; never a download that waits for ever
        assertIs<DownloadEvent.BookDownloadError>(download(book))
        assertEquals(emptyList(), env!!.downloadedFiles(), "a partial file was left on disk")
        assertNull(stored(book)?.takeIf { it.fileDownloaded })
    }

    @Test
    fun aServerGoneBeforeTheDownloadEndsInAnErrorAndLeavesNothing() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        proxy!!.refuses = true

        val result = runCatching { download(book) }
        // an error the download list can show, never one that escapes the download
        val event = result.getOrElse { throw AssertionError("the download threw: $it", it) }
        assertIs<DownloadEvent.BookDownloadError>(event)
        assertEquals(emptyList(), env!!.downloadedFiles())
        assertNull(stored(book))
    }

    @Test
    fun pagesReadOfflineReachTheRealServer() = runBlocking {
        if (!given) return@runBlocking
        val env = env!!
        val book = aBook()
        val before = json("/api/v1/books/${book.id}")["readProgress"]
        restore += {
            if (before == null || before.toString() == "null") ask("/api/v1/books/${book.id}/read-progress", "DELETE")
            else {
                val page = before.jsonObject["page"]!!.jsonPrimitive.int
                ask("/api/v1/books/${book.id}/read-progress", "PATCH", """{"page":$page}""")
            }
        }
        assertIs<DownloadEvent.BookDownloadCompleted>(download(book))
        val me = env.clients.userClient().getMe()
        env.repositories.offlineSettingsRepository.putUserId(me.id)
        env.isOffline.value = true
        val page = 2
        env.eventually("progress stored offline") {
            val update = KomgaBookReadProgressUpdateRequest(page = page)
            env.offline.komgaApi.bookApi.markReadProgress(KomgaBookId(book.id), update)
            env.repositories.readProgressRepository.find(KomgaBookId(book.id), me.id)?.page == page
        }

        env.isOffline.value = false
        env.onlineUser.value = me

        env.eventually("the real server has page $page", timeout = 60.seconds) {
            val progress = json("/api/v1/books/${book.id}")["readProgress"]
            progress != null && progress.toString() != "null" && progress.jsonObject["page"]?.jsonPrimitive?.int == page
        }
    }

    /** The server's page of [book] for the test user, or null when it has no progress. */
    private fun serverPage(book: Book): Int? {
        val progress = json("/api/v1/books/${book.id}")["readProgress"]
        if (progress == null || progress.toString() == "null") return null
        return progress.jsonObject["page"]!!.jsonPrimitive.int
    }

    /** Another device reads [book] to [page]: Komga stamps it with its own time. */
    private fun readElsewhere(book: Book, page: Int) {
        ask("/api/v1/books/${book.id}/read-progress", "PATCH", """{"page":$page}""")
    }

    /** Puts the server's progress of [book] back as it was, after the test. */
    private fun keepServerProgress(book: Book) {
        val before = serverPage(book)
        restore += {
            if (before == null) ask("/api/v1/books/${book.id}/read-progress", "DELETE")
            else readElsewhere(book, before)
        }
    }

    /** This device's clock is [skew] off from now on (until the test ends). */
    private fun deviceClockOff(skew: Duration) {
        ServerClocks.shared.deviceNow = { Clock.System.now() + skew }
        restore += { ServerClocks.shared.deviceNow = { Clock.System.now() } }
    }

    /** [book] downloaded and the app offline, signed in as the test user. */
    private suspend fun downloadedAndOffline(book: Book): KomgaUser {
        val env = env!!
        assertIs<DownloadEvent.BookDownloadCompleted>(download(book))
        val me = env.clients.userClient().getMe()
        env.repositories.offlineSettingsRepository.putUserId(me.id)
        env.isOffline.value = true
        return me
    }

    /** Read to [page] offline, stamped with the device's own (maybe wrong) time, as the reader does. */
    private suspend fun readOffline(book: Book, me: KomgaUser, page: Int) {
        val now = ServerClocks.shared.deviceNow()
        env!!.repositories.readProgressRepository.save(
            OfflineReadProgress(
                KomgaBookId(book.id), me.id, page, completed = false,
                readDate = now, createdDate = now, lastModifiedDate = now,
            )
        )
    }

    /** Back online; returns once the progress sync has run (the server's sync date changed). */
    private suspend fun onlineAndSynced(me: KomgaUser) {
        val env = env!!
        val server = env.repositories.mediaServerRepository
        val before = server.findByUserId(me.id)?.readProgressSyncDate
        env.isOffline.value = false
        env.onlineUser.value = me
        env.eventually("the progress sync ran", timeout = 60.seconds) {
            server.findByUserId(me.id)?.readProgressSyncDate.let { it != null && it != before }
        }
    }

    @Test
    fun aDeviceClockAheadDoesNotOverwriteProgressMadeLaterElsewhere() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        keepServerProgress(book)
        deviceClockOff(3.hours)
        val me = downloadedAndOffline(book)
        readOffline(book, me, 2)
        Thread.sleep(1_500)    // then, later, another device reads further
        readElsewhere(book, 3)

        onlineAndSynced(me)

        assertEquals(3, serverPage(book), "the later reading elsewhere is kept")
    }

    @Test
    fun aDeviceClockBehindStillSendsWhatWasReadOfflineLater() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        keepServerProgress(book)
        deviceClockOff(-3.hours)
        readElsewhere(book, 3)
        Thread.sleep(1_500)    // then, later, this device reads offline
        val me = downloadedAndOffline(book)
        readOffline(book, me, 2)

        onlineAndSynced(me)

        assertEquals(2, serverPage(book), "the later reading on this device goes up")
    }

    @Test
    fun readingAfterTheClockWasPutBackIsStillSent() = runBlocking {
        if (!given) return@runBlocking
        val book = aBook()
        keepServerProgress(book)
        readElsewhere(book, 1)
        val me = downloadedAndOffline(book)
        // the last sync happened while the clock was a day ahead; it has been put right since
        val server = assertNotNull(env!!.repositories.mediaServerRepository.findByUserId(me.id))
        env!!.repositories.mediaServerRepository.setReadProgressSyncDate(server.id, Clock.System.now() + 1.days)
        Thread.sleep(1_500)
        readOffline(book, me, 2)

        onlineAndSynced(me)

        assertEquals(2, serverPage(book), "what was read after the clock was put back goes up")
    }

    private companion object {
        /** Half of it is well past the answer's head: a connection cut inside that is asked again, without an error. */
        const val SMALLEST = 50_000

        /** Shorter than the app's 30 s, so the test is quick; what's tested is that it ends at all. */
        const val SOCKET_TIMEOUT = 5_000L
        val DOWNLOAD_LIMIT = 60.seconds
    }
}
