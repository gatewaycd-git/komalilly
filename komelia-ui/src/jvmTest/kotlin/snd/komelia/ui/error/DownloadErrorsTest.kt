// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import snd.komelia.offline.sync.model.LoggedEvent
import kotlin.test.assertFalse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.api.SeveralServersInOneListException
import snd.komelia.offline.server.KeepingDownloadsException
import snd.komelia.offline.server.KeepingProblem
import snd.komelia.secrets.PasswordNotDeletedException
import kotlin.test.assertContains
import kotlin.test.assertNotEquals
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.offline.sync.DownloadFolderException
import snd.komelia.offline.sync.DownloadNotDeletedException
import snd.komelia.offline.sync.DownloadNotSavedException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

/** A file that can't be saved or deleted here is told of in its own words, not as a server that can't be reached. */
class DownloadErrorsTest {
    @Test
    fun `the words for files are their own`() {
        val inUse = IOException("The process cannot access the file because it is being used by another process")
        assertEquals(ErrorKind.OWN_WORDS, errorKind(DownloadNotSavedException(inUse)))
        assertEquals(ErrorKind.OWN_WORDS, errorKind(DownloadNotDeletedException(listOf("Book.cbz"))))
        assertEquals(ErrorKind.OWN_WORDS, errorKind(DownloadFolderException(IOException("D:\\Comics"))))
    }

    @Test
    fun `a full device is still said to be full`() {
        val full = IOException("No space left on device")
        assertEquals(ErrorKind.DEVICE_FULL, errorKind(DownloadNotSavedException(full)))
    }

    @Test
    fun `each of the app's own errors has words`() = runBlocking {
        val errors = listOf(
            DownloadNotSavedException(), DownloadFolderException(IOException("D:\\Comics")),
            DownloadNotDeletedException(listOf("1.cbz")),
            DownloadNotDeletedException(listOf("1.cbz", "2.cbz", "3.cbz", "4.cbz"), isOutOfReach = true),
            KeepingDownloadsException(KeepingProblem.NotInOneFolder),
            KeepingDownloadsException(KeepingProblem.CantRename),
            KeepingDownloadsException(KeepingProblem.NotAdded(listOf("Comics", "Manga"), "D:\\Kept")),
            PasswordNotDeletedException(),
            SeveralServersInOneListException(isCollection = true),
            SeveralServersInOneListException(isCollection = false),
        )
        val said = errors.map { plainErrorText(it) }
        errors.zip(said).forEach { (error, words) -> assertNotEquals(error.message, words) }
        assertEquals(said.size, said.distinct().size)
        assertEquals("“1.cbz” couldn’t be deleted and is still in your download folder.", said[2])
        assertEquals(
            "4 files couldn’t be deleted, as the download folder can’t be reached right now. " +
                "“1.cbz”, “2.cbz”, “3.cbz”, …",
            said[3],
        )
        assertContains(said[6], "Comics, Manga couldn’t be made a local library. The books are in D:\\Kept:")
    }

    @Test
    fun `a notice is said in the words of the strings file`() = runBlocking {
        val notifications = notificationsWithWords()
        notifications.tell(AppNotifications.Notice.OldServer("Cornflower"))
        val said = notifications.getNotifications().first().single().message
        assertEquals("Cornflower is older than Komga 1.26.0, so its older lookups are used. All filters work.", said)
    }

    @Test
    fun `each entry of the offline log has words, and says what it is about`() = runBlocking {
        val aboutTheApp = setOf(LoggedEvent.SYNC_FAILED, LoggedEvent.TASK_FAILED)
        val said = LoggedEvent.entries.associateWith { loggedText(it, "Web of Mystery") }
        assertEquals(LoggedEvent.entries.size, said.values.distinct().size)
        said.forEach { (event, words) ->
            assertEquals(event !in aboutTheApp, "Web of Mystery" in words, words)
            assertFalse("%1" in words, words)
        }
        assertEquals("Web of Mystery couldn’t be downloaded", said[LoggedEvent.NOT_DOWNLOADED])
        assertEquals("Sync failed", said[LoggedEvent.SYNC_FAILED])
    }
}
