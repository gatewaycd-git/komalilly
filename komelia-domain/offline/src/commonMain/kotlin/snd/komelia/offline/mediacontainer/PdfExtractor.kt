// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile

/**
 * Renders pages of a locally stored PDF to encoded images. One that is protected is opened with the passwords that are
 * known; when none fits, an [snd.komelia.offline.local.UnreadableArchiveException] says so.
 */
interface PdfExtractor {
    /**
     * @param pageIndex zero-based page index
     * @return encoded image bytes (any format the reader's image decoder accepts)
     */
    fun renderPage(file: PlatformFile, pageIndex: Int): ByteArray

    /** The number of pages, used when a local library adds a PDF. */
    fun pageCount(file: PlatformFile): Int

    /** Whether [password] opens it; also true when it needs none. */
    fun opensWith(file: PlatformFile, password: String): Boolean
}
