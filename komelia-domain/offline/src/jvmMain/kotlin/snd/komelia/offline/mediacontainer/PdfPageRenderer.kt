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
import snd.komelia.image.DamagedScanException
import snd.komelia.image.UnsupportedPictureException
import snd.komelia.image.UnsupportedScanException
import java.awt.image.BufferedImage
import java.io.IOException

/**
 * Draws a PDF's pages with PDFBox, and tells of pictures it left out: those of a kind Java can't read (JPEG 2000:
 * scans, mostly), damaged ones, which PDFBox only logs, and those there is no memory for. One page at a time.
 */
class PdfPageRenderer(document: PDDocument) {
    private var leftOut: IOException? = null

    private val renderer = object : PDFRenderer(document) {
        override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer = object : PageDrawer(parameters) {
            /** A damaged scan can say it is a million times as large as it is. [operands]: PDFBox passes null, too. */
            override fun processOperator(operator: Operator, operands: List<COSBase>?) = try {
                super.processOperator(operator, operands)
            } catch (e: OutOfMemoryError) {
                if (operator.name != DRAW_PICTURE) throw e
                operatorException(operator, operands, NoMemoryForPictureException(e))
            }

            override fun operatorException(operator: Operator, operands: List<COSBase>?, exception: IOException) {
                val isOfOtherKind = exception is MissingImageReaderException
                val isFirstDamaged = operator.name == DRAW_PICTURE && leftOut == null
                if (isOfOtherKind || isFirstDamaged) leftOut = exception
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

    private companion object {
        /** What a page's instructions call it. */
        const val DRAW_PICTURE = "Do"
    }
}

/** [leftOut]: why a picture of the page isn't there, null when all are. */
class DrawnPage(val picture: BufferedImage, val leftOut: IOException?) {
    /**
     * Why there is nothing to see: the page's picture was left out. Such a page came out white, and nothing was said.
     * Null when there is something to see, or the page is meant to be white.
     */
    fun nothingToSee(): UnsupportedPictureException? = when {
        leftOut == null || !picture.isBlank() -> null
        leftOut is MissingImageReaderException -> UnsupportedScanException(leftOut)
        else -> DamagedScanException(leftOut)
    }
}

class NoMemoryForPictureException(cause: OutOfMemoryError) : IOException("no memory for a picture", cause)

/** Nothing but white. */
fun BufferedImage.isBlank(): Boolean {
    val row = IntArray(width)
    return (0 until height).all { y -> getRGB(0, y, width, 1, row, 0, width).all { it == WHITE } }
}

private const val WHITE = -1
