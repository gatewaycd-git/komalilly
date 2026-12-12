// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.jetbrains.compose.resources.StringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_book_file_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_book_file_replaced
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours

class OpenBookWatchTest {
    private val opened = TestData.book("b1")
    private val replaced = opened.copy(fileLastModified = opened.fileLastModified + 1.hours, sizeBytes = 2)

    /** What the server says of the book now; null: it has none. */
    private var now: KomeliaBook? = opened
    private var isLocalCopy = false
    private var shown = opened
    private val changes = mutableListOf<OpenBookChange>()
    private val said = mutableListOf<StringResource>()
    private val events = MutableSharedFlow<KomgaEvent>()
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("isContentLocal") -> isLocalCopy
            method.name.startsWith("getOne") -> suspending(args) { now ?: throw notFound() }
            else -> null
        }
    }
    private val watch = OpenBookWatch(
        bookApi = bookApi,
        events = events,
        notifications = AppNotifications(),
        current = { shown },
        isLocalLibrary = { it.value == "on-device" },
        onChange = { change ->
            changes += change
            shown = change.book
            true
        },
        say = { said += it },
    ).also { it.start(scope) }

    @AfterTest
    fun cleanup() = scope.cancel()

    private suspend fun notFound(): ClientRequestException {
        val client = HttpClient(NotFoundEngine()) { expectSuccess = true }
        return try {
            client.get("http://komga/")
            error("expected a 404")
        } catch (e: ClientRequestException) {
            e
        }
    }

    /** A server that has nothing. */
    private class NotFoundEngine : HttpClientEngineBase("not found") {
        override val config = HttpClientEngineConfig()

        @InternalAPI
        override suspend fun execute(data: HttpRequestData) = HttpResponseData(
            HttpStatusCode.NotFound, GMTDate(), Headers.Empty, HttpProtocolVersion.HTTP_1_1,
            ByteReadChannel(ByteArray(0)), callContext(),
        )
    }

    private fun bookChanged() = runBlocking {
        withTimeout(5_000) {
            events.emit(KomgaEvent.BookChanged(opened.id, KomgaSeriesId("s"), KomgaLibraryId("l")))
            // once this one is taken, the one before it has been dealt with
            events.emit(KomgaEvent.BookChanged(KomgaBookId("other"), KomgaSeriesId("s"), KomgaLibraryId("l")))
            yield()
        }
    }

    @Test
    fun `a changed title or reading place leaves the reader alone`() {
        now = opened.copy(name = "Another name")
        bookChanged()
        assertEquals(0, changes.size)
        assertEquals(emptyList(), said)
    }

    @Test
    fun `a replaced file is shown and said once`() {
        now = replaced
        bookChanged()
        bookChanged()
        assertEquals(listOf(false), changes.map { it.isBack })
        assertEquals(listOf(Res.string.reader_book_file_replaced), said)
    }

    @Test
    fun `while Komga is still reading the new file nothing is done`() {
        now = replaced.copy(media = replaced.media.copy(status = KomgaMediaStatus.OUTDATED))
        bookChanged()
        assertEquals(0, changes.size)
        now = replaced
        bookChanged()
        assertEquals(1, changes.size)
    }

    @Test
    fun `a new file on the server doesn't change the downloaded copy being read`() {
        shown = opened.copy(downloaded = true, localFileLastModified = opened.fileLastModified)
        isLocalCopy = true
        now = shown.copy(fileLastModified = replaced.fileLastModified)
        bookChanged()
        assertEquals(0, changes.size)
        // the update is downloaded
        now = now!!.copy(localFileLastModified = replaced.fileLastModified)
        bookChanged()
        assertEquals(1, changes.size)
    }

    @Test
    fun `a book that is gone is said once, however many pages are turned`() = runBlocking {
        now = null
        bookChanged()
        repeat(3) { watch.unlessGone(shown) { throw notFound() } }
        assertEquals(listOf(Res.string.reader_book_file_gone), said)
        assertEquals(0, changes.size)
    }

    @Test
    fun `a file that comes back loads the failed pages again, without a word`() {
        now = opened.copy(deleted = true)
        bookChanged()
        now = opened
        bookChanged()
        assertEquals(listOf(Res.string.reader_book_file_gone), said)
        assertEquals(listOf(true), changes.map { it.isBack })
    }

    @Test
    fun `a file gone from a library on the device is said`() {
        shown = opened.copy(libraryId = KomgaLibraryId("on-device"))
        isLocalCopy = true
        now = shown.copy(deleted = true)
        bookChanged()
        assertEquals(listOf(Res.string.reader_book_file_gone), said)
    }

    @Test
    fun `a downloaded book Komga no longer has is read on, without a word`() {
        isLocalCopy = true
        now = opened.copy(deleted = true)
        bookChanged()
        assertEquals(emptyList(), said)
    }
}
