// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import io.github.vinceglb.filekit.PlatformFile
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import snd.komelia.image.UnsupportedScanException
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.UnreadableArchiveException
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * Renders PDF pages with Apache PDFBox (the same library Komga uses server side).
 *
 * PDDocument is not thread safe, so all access is serialized. The most recently used document is kept open
 * to avoid reloading the file for every page, as long as it is still the file there.
 */
class PdfBoxExtractor(private val passwords: ArchivePasswords = ArchivePasswords()) : PdfExtractor {
    private val lock = Any()
    private var openPath: String? = null
    private var openDocument: PDDocument? = null
    private var openRenderer: PdfPageRenderer? = null

    override fun renderPage(file: PlatformFile, pageIndex: Int): ByteArray = synchronized(lock) {
        val (document, renderer) = documentFor(file.file)
        require(pageIndex in 0 until document.numberOfPages) {
            "Page index $pageIndex is out of bounds. Document has ${document.numberOfPages} pages"
        }

        // rotation swaps the displayed width and height
        val page = document.getPage(pageIndex)
        val box = page.cropBox
        val rotated = page.rotation % 180 != 0
        val pageWidth = if (rotated) box.height else box.width
        val pageHeight = if (rotated) box.width else box.height
        val (width, _) = pdfRenderSize(pageWidth, pageHeight)
        val scale = width / pageWidth

        val drawn = renderer.draw(pageIndex, scale)
        // a scan that can't be read here came out as a white page, and nothing was said
        drawn.leftOut?.let { if (drawn.isBlank()) throw UnsupportedScanException(it) }
        encodeJpeg(drawn.picture)
    }

    override fun pageCount(file: PlatformFile): Int = synchronized(lock) { documentFor(file.file).first.numberOfPages }

    private fun documentFor(file: File): Pair<PDDocument, PdfPageRenderer> {
        val path = "${file.absolutePath} ${file.length()} ${file.lastModified()}"
        val document = openDocument
        val renderer = openRenderer
        if (document != null && renderer != null && openPath == path) return document to renderer

        closeCurrent()
        val newDocument = load(file)
        val newRenderer = PdfPageRenderer(newDocument)
        openPath = path
        openDocument = newDocument
        openRenderer = newRenderer
        return newDocument to newRenderer
    }

    override fun opensWith(file: PlatformFile, password: String): Boolean = try {
        Loader.loadPDF(file.file, password).close()
        true
    } catch (_: InvalidPasswordException) {
        false
    }

    private fun load(file: File): PDDocument = try {
        Loader.loadPDF(file)
    } catch (e: InvalidPasswordException) {
        passwords.known.firstNotNullOfOrNull { password ->
            try {
                Loader.loadPDF(file, password)
            } catch (_: InvalidPasswordException) {
                null
            }
        } ?: throw UnreadableArchiveException(LocalBookTrouble.NEEDS_PASSWORD, e)
    }

    private fun closeCurrent() {
        runCatching { openDocument?.close() }
        openDocument = null
        openRenderer = null
        openPath = null
    }
}

/** A drawn PDF page as a JPEG. */
fun encodeJpeg(image: BufferedImage): ByteArray {
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    try {
        val params = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = PDF_PAGE_JPEG_QUALITY / 100f
        }
        return ByteArrayOutputStream().use { out ->
            ImageIO.createImageOutputStream(out).use { imageOut ->
                writer.output = imageOut
                writer.write(null, IIOImage(image, null, null), params)
            }
            out.toByteArray()
        }
    } finally {
        writer.dispose()
    }
}
