// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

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
}
