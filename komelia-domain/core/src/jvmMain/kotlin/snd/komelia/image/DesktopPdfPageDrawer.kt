// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.apache.pdfbox.Loader
import org.apache.pdfbox.contentstream.operator.Operator
import org.apache.pdfbox.cos.COSBase
import org.apache.pdfbox.filter.MissingImageReaderException
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.rendering.PageDrawer
import org.apache.pdfbox.rendering.PageDrawerParameters
import snd.komelia.offline.mediacontainer.encodeJpeg
import java.awt.GraphicsEnvironment
import java.io.IOException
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
        // RGB: on a white background
        Renderer(document).renderImage(0, size.width / width.coerceAtLeast(1f), ImageType.RGB)
    }

    /** PDFBox leaves out a picture of a kind Java can't read (JPEG 2000, JBIG2: scans, mostly) and only logs it. */
    private class Renderer(document: PDDocument) : PDFRenderer(document) {
        override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer = object : PageDrawer(parameters) {
            override fun operatorException(operator: Operator, operands: List<COSBase>, exception: IOException) {
                if (exception is MissingImageReaderException) throw exception
                super.operatorException(operator, operands, exception)
            }
        }
    }
}

private fun largestScreenShortSide(): Int = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
        .maxOf { minOf(it.displayMode.width, it.displayMode.height) }
}.getOrDefault(0)    // no screen that can be asked: the smallest size a page is drawn at
