// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import kotlinx.io.IOException
import snd.komelia.image.DamagedScanException
import snd.komelia.image.UnsupportedPictureException
import snd.komelia.image.UnsupportedScanException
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
    fun aScanInAPdfIsNotCalledABmp() {
        val error = UnsupportedScanException(IOException("Cannot read JPEG2000 image"))
        val kinds = listOf(pageErrorKind(error, isLocalCopy = true), pageErrorKind(error, isLocalCopy = true, true))
        assertEquals(listOf(PageErrorKind.UNSUPPORTED_SCAN, PageErrorKind.UNSUPPORTED_SCAN), kinds)
        assertEquals(false, PageErrorKind.UNSUPPORTED_SCAN.canBeTriedAgain)
        assertEquals(true, PageErrorKind.LOCAL_FILE.canBeTriedAgain)
    }

    @Test
    fun aDamagedScanSaysWhereItIsDamaged() {
        val error = DamagedScanException(IOException("Could not read JBIG2 image"))
        assertEquals(PageErrorKind.DAMAGED_SCAN, pageErrorKind(error, isLocalCopy = false))
        assertEquals(PageErrorKind.DAMAGED_SCAN, pageErrorKind(error, isLocalCopy = true, isLocalLibrary = true))
        // this one can be downloaded again
        assertEquals(PageErrorKind.LOCAL_FILE, pageErrorKind(error, isLocalCopy = true))
    }

    @Test
    fun anythingElseIsAGeneralFailure() {
        assertEquals(PageErrorKind.UNKNOWN, pageErrorKind(IllegalArgumentException("x"), isLocalCopy = false))
        assertEquals(PageErrorKind.UNKNOWN, pageErrorKind(IllegalArgumentException("x"), isLocalCopy = null))
    }

    /** fork (19 Dec): the system's leave to read the book's folder is gone (Android's "Permission Denial"). */
    @Test
    fun aLocalLibrarysFolderTheAppMayNoLongerReadIsSaidSo() {
        val refusal = SecurityException("Permission Denial: reading ExternalStorageProvider")
        val denied = IllegalStateException("page", refusal)
        assertEquals(PageErrorKind.FOLDER_NO_LEAVE, pageErrorKind(denied, isLocalCopy = true, isLocalLibrary = true))
        // told by the bud's mark too, whatever the error says
        val other = IOException("no such file")
        assertEquals(
            PageErrorKind.FOLDER_NO_LEAVE,
            pageErrorKind(other, isLocalCopy = true, isLocalLibrary = true, noLeave = true),
        )
        // a downloaded copy has no picked folder: not this
        assertEquals(PageErrorKind.LOCAL_FILE, pageErrorKind(denied, isLocalCopy = true))
    }

    /** fork (19 Dec): a computer's file permissions shut the app out of a local library's file. */
    @Test
    fun aLocalLibrarysFileThePermissionsShutOutIsSaidSo() {
        val denied = IllegalStateException("page", java.nio.file.AccessDeniedException("/books/Kept/Kept 01.cbz"))
        assertEquals(PageErrorKind.FILE_NO_LEAVE, pageErrorKind(denied, isLocalCopy = true, isLocalLibrary = true))
        val javaIo = java.io.FileNotFoundException("/books/Kept 01.cbz (Permission denied)")
        assertEquals(PageErrorKind.FILE_NO_LEAVE, pageErrorKind(javaIo, isLocalCopy = true, isLocalLibrary = true))
    }
}
