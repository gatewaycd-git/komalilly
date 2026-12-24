// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import org.apache.pdfbox.contentstream.operator.Operator
import org.apache.pdfbox.cos.COSBase
import org.apache.pdfbox.filter.MissingImageReaderException
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.rendering.PageDrawer
import org.apache.pdfbox.rendering.PageDrawerParameters
import java.awt.image.BufferedImage
import java.io.IOException

/**
 * Draws a PDF's pages with PDFBox, and tells of pictures it left out: those of a kind Java can't read (JPEG 2000,
 * JBIG2: scans, mostly), which PDFBox only logs. One page at a time.
 */
class PdfPageRenderer(document: PDDocument) {
    private var leftOut: MissingImageReaderException? = null

    private val renderer = object : PDFRenderer(document) {
        override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer = object : PageDrawer(parameters) {
            override fun operatorException(operator: Operator, operands: List<COSBase>, exception: IOException) {
                if (exception is MissingImageReaderException) leftOut = exception
                super.operatorException(operator, operands, exception)
            }
        }
    }

    /** The page on a white background, [scale] times its size. */
    fun draw(pageIndex: Int, scale: Float): DrawnPage {
        leftOut = null
        val picture = renderer.renderImage(pageIndex, scale, ImageType.RGB)
        return DrawnPage(picture, leftOut)
    }
}

/** [leftOut]: why a picture of the page isn't there, null when all are. */
class DrawnPage(val picture: BufferedImage, val leftOut: MissingImageReaderException?) {
    /** Nothing but the background. */
    fun isBlank(): Boolean {
        val row = IntArray(picture.width)
        return (0 until picture.height).all { y ->
            picture.getRGB(0, y, picture.width, 1, row, 0, picture.width).all { it == WHITE }
        }
    }

    private companion object {
        const val WHITE = -1
    }
}
