// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.apache.pdfbox.Loader
import org.apache.pdfbox.filter.MissingImageReaderException
import org.apache.pdfbox.pdmodel.PDDocument
import snd.komelia.offline.mediacontainer.NoMemoryForPictureException
import snd.komelia.offline.mediacontainer.PdfPageRenderer
import snd.komelia.offline.mediacontainer.encodeJpeg
import snd.komelia.offline.mediacontainer.isBlank
import java.awt.GraphicsEnvironment
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/** Draws with Apache PDFBox, as Komga does. [screenShortSide]: of the largest screen, in pixels (see [pdfPageSize]). */
class DesktopPdfPageDrawer(
    private val screenShortSide: () -> Int = ::largestScreenShortSide,
) : PdfPageDrawer {
    // each keeps a processor busy and takes up to 48 MB for its picture
    private val twoAtATime = Semaphore(2)

    override suspend fun draw(pdf: ByteArray): ByteArray = withContext(Dispatchers.IO) {
        twoAtATime.withPermit {
            try {
                Loader.loadPDF(pdf).use { encodeJpeg(drawFirstPage(it)) }
            } catch (e: Error) {
                // out of memory, or nested too deep: Komga draws it then
                throw IOException("can't draw the page: $e", e)
            }
        }
    }

    private fun drawFirstPage(document: PDDocument) = document.getPage(0).let { page ->
        // rotation swaps the displayed width and height
        val upright = page.rotation % 180 == 0
        val width = if (upright) page.cropBox.width else page.cropBox.height
        val height = if (upright) page.cropBox.height else page.cropBox.width
        val size = pdfPageSize(width.roundToInt(), height.roundToInt(), screenShortSide())
        val drawn = PdfPageRenderer(document).draw(0, size.width / width.coerceAtLeast(1f))
        val leftOut = drawn.leftOut
        // PDFBox leaves out a picture of a kind Java can't read; Komga may have what it takes to read it
        if (leftOut is MissingImageReaderException) throw leftOut
        drawn.nothingToSee()?.let { throw it }
        // Komga may have more memory
        if (leftOut is NoMemoryForPictureException) throw leftOut
        drawn.picture
    }

    override suspend fun isBlank(picture: ByteArray): Boolean = withContext(Dispatchers.IO) {
        // null: a kind of picture that isn't known here, so nothing can be said of it
        runCatching { ImageIO.read(ByteArrayInputStream(picture)) }.getOrNull()?.isBlank() ?: false
    }
}

private fun largestScreenShortSide(): Int = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
        .maxOf { minOf(it.displayMode.width, it.displayMode.height) }
}.getOrDefault(0)    // no screen that can be asked: the smallest size a page is drawn at
