// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.offline.sync.DownloadFolderException
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadError
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

/** What the user is told of downloads that failed, wherever in the app they are. */
@OptIn(ExperimentalCoroutinesApi::class)
class FailedDownloadsTest {
    private val folderGone = DownloadFolderException(
        IllegalStateException("Can't create subdirectory in content://com.android.externalstorage.documents/tree/1234")
    )
    private val full = IOException("write failed: ENOSPC (No space left on device)")
    private val noAnswer = IOException("Failed to connect to komga.home/10.0.0.2:25600")

    private val events = MutableSharedFlow<DownloadEvent>()
    private val told = mutableListOf<FailedDownloads>()

    private fun TestScope.listen() {
        backgroundScope.launch { events.failedDownloads().collect { told += it } }
        runCurrent()
    }

    private suspend fun fails(id: String, error: Throwable, willRetry: Boolean = false, named: Boolean = true) =
        events.emit(
            BookDownloadError(KomgaBookId(id), error, if (named) TestData.komgaBook(id) else null, willRetry)
        )

    @Test
    fun `a series' books that fail for the same reason are told of together`() = runTest {
        listen()
        for (number in 1..5) {
            fails("Book $number", if (number == 3) full else folderGone)
            advanceTimeBy(1.seconds)
        }
        assertEquals(emptyList(), told, "more may come")
        advanceTimeBy(3.seconds)

        assertEquals(
            listOf(folderGone to listOf<String?>("Book 1", "Book 2", "Book 4", "Book 5"), full to listOf("Book 3")),
            told.map { it.error to it.titles },
        )

        fails("Book 6", folderGone)
        advanceTimeBy(3.seconds)
        assertEquals(listOf<String?>("Book 6"), told.last().titles, "those told of aren't told of again")
    }

    @Test
    fun `one that is tried again or was cancelled is not told of`() = runTest {
        listen()
        fails("Book 1", noAnswer, willRetry = true)
        fails("Book 2", CancellationException("cancelled"))
        advanceTimeBy(5.seconds)
        assertEquals(emptyList(), told)
    }

    private fun notices(failed: FailedDownloads, notifications: AppNotifications = AppNotifications()) = runBlocking {
        notifications.tellOf(failed)
        notifications.getNotifications().first().map { (it as AppNotification.Error).message }
    }

    @Test
    fun `the notice names the book or counts them, and says why without technical text`() {
        val why = "The download folder can't be used right now. If it's on a memory card or a drive, connect it " +
            "again. You can also choose another folder in Settings › Downloads & offline."
        assertEquals(
            listOf("“Book 1” couldn’t be downloaded. $why"), notices(FailedDownloads(listOf("Book 1"), folderGone)),
        )
        assertEquals(
            listOf("3 books couldn’t be downloaded. $why"),
            notices(FailedDownloads(listOf("Book 1", null, "Book 3"), folderGone)),
        )
        assertEquals(
            listOf("A book couldn’t be downloaded. $why"), notices(FailedDownloads(listOf(null), folderGone)),
        )
    }

    @Test
    fun `a full device is said to be full, and is not taken for the server`() {
        val notifications = AppNotifications().apply {
            onServerUnreachableError = { error("the server has nothing to do with it") }
        }
        val words = notices(FailedDownloads(listOf("Book 1"), full), notifications).single()
        assertEquals(true, words.startsWith("“Book 1” couldn’t be downloaded. This device is full."), words)
        assertFalse("ENOSPC" in words)
    }

    @Test
    fun `a server that does not answer is left to the bar that says so`() {
        var checks = 0
        val notifications = AppNotifications().apply { onServerUnreachableError = { checks++ } }
        assertEquals(emptyList(), notices(FailedDownloads(listOf("Book 1"), noAnswer), notifications))
        assertEquals(1, checks, "the server is checked at once")
    }
}
