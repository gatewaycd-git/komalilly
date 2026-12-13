// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import kotlinx.io.IOException
import snd.komelia.image.UnsupportedPictureException
import snd.komelia.offline.mediacontainer.BookNotDownloadedException
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which plain sentence a failed reader page gets. */
class PageErrorKindTest {

    @Test
    fun noConnectionWhileStreamingSaysTheServerIsOutOfReach() {
        assertEquals(PageErrorKind.NETWORK, pageErrorKind(IOException("Failed to connect"), isLocalCopy = false))
    }

    @Test
    fun aBookWithoutItsFileWhileTheServerIsDownSaysItIsNotDownloaded() {
        // seen on the phone: the server went down while streaming and the reader switched to the device data
        assertEquals(PageErrorKind.NOT_DOWNLOADED, pageErrorKind(BookNotDownloadedException("b1"), isLocalCopy = false))
        assertEquals(PageErrorKind.NOT_DOWNLOADED, pageErrorKind(BookNotDownloadedException("b1"), isLocalCopy = true))
    }

    @Test
    fun aFailureReadingTheDownloadedCopyBlamesTheFile() {
        assertEquals(PageErrorKind.LOCAL_FILE, pageErrorKind(IllegalArgumentException("bad zip"), isLocalCopy = true))
    }

    @Test
    fun aLocalLibrarysBookIsNeverCalledADownload() {
        val kind = pageErrorKind(IOException("no such file"), isLocalCopy = true, isLocalLibrary = true)
        assertEquals(PageErrorKind.LOCAL_LIBRARY_FILE, kind)
    }

    @Test
    fun aPictureThatCanNeverBeShownSaysSoWhereverTheBookIs() {
        val error = UnsupportedPictureException("BMP with compression 1")
        assertEquals(PageErrorKind.UNSUPPORTED, pageErrorKind(error, isLocalCopy = false))
        assertEquals(PageErrorKind.UNSUPPORTED, pageErrorKind(error, isLocalCopy = true, isLocalLibrary = true))
        assertEquals(PageErrorKind.UNSUPPORTED, pageErrorKind(IllegalStateException(error), isLocalCopy = true))
    }

    @Test
    fun anythingElseIsAGeneralFailure() {
        assertEquals(PageErrorKind.UNKNOWN, pageErrorKind(IllegalArgumentException("x"), isLocalCopy = false))
        assertEquals(PageErrorKind.UNKNOWN, pageErrorKind(IllegalArgumentException("x"), isLocalCopy = null))
    }
}
