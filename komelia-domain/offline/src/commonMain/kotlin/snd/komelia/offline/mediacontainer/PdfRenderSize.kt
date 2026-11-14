// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val TARGET_LONG_SIDE = 2400f
private const val MIN_SHORT_SIDE = 1200f
private const val MAX_PIXELS = 8_000_000f

/** JPEG quality (0-100) for rendered PDF pages. */
const val PDF_PAGE_JPEG_QUALITY = 90

/**
 * Pixel size to render a PDF page at, shared by all platform renderers so pages look the same everywhere.
 *
 * The long side targets [TARGET_LONG_SIDE] px, the short side is kept at least [MIN_SHORT_SIDE] px so very
 * tall or wide pages stay legible, and the total is capped at [MAX_PIXELS] to bound bitmap memory.
 *
 * @param pageWidth page width in points (1/72 inch)
 * @param pageHeight page height in points (1/72 inch)
 */
fun pdfRenderSize(pageWidth: Float, pageHeight: Float): Pair<Int, Int> {
    val w = max(pageWidth, 1f)
    val h = max(pageHeight, 1f)
    var scale = TARGET_LONG_SIDE / max(w, h)
    scale = max(scale, MIN_SHORT_SIDE / min(w, h))
    if (w * h * scale * scale > MAX_PIXELS) scale = sqrt(MAX_PIXELS / (w * h))
    return max((w * scale).roundToInt(), 1) to max((h * scale).roundToInt(), 1)
}
