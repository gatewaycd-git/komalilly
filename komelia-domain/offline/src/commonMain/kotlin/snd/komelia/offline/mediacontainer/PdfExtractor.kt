// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile

/** Renders pages of a locally stored PDF to encoded images. */
interface PdfExtractor {
    /**
     * @param pageIndex zero-based page index
     * @return encoded image bytes (any format the reader's image decoder accepts)
     */
    fun renderPage(file: PlatformFile, pageIndex: Int): ByteArray

    /** The number of pages, used when a local library adds a PDF. */
    fun pageCount(file: PlatformFile): Int
}
