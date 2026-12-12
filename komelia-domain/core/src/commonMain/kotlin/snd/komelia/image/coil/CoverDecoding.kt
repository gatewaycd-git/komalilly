// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import coil3.Image
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * How many covers are decoded at once on a device with [processors] cores: never more than half of them, so a screen
 * full of covers can't keep every background thread busy. The app's texts and icons are loaded by those threads while
 * the screen waits for them: with no limit, opening Browse froze for most of a second on a tablet.
 */
internal fun coversAtOnce(processors: Int): Int = (processors / 2).coerceIn(1, MOST_COVERS_AT_ONCE)

/** More at once than this gains nothing: the rest of a phone's or tablet's cores are its slow ones. */
private const val MOST_COVERS_AT_ONCE = 4

internal expect fun processorCount(): Int

/**
 * [encoded] as a picture of [width] x [height] (cut to fill it when [crop], otherwise fitted inside), by the
 * platform's own decoder where it has a fast one: on Android about ten times as fast as vips for a cover. Null when
 * there is none or it can't read this picture; vips then decodes it.
 */
internal expect suspend fun decodeCoverByPlatform(encoded: ByteArray, width: Int, height: Int, crop: Boolean): Image?

/** A picture scaled to [scaledWidth] x [scaledHeight], of which the part from [left], [top] is kept. */
internal data class CoverCut(
    val scaledWidth: Int,
    val scaledHeight: Int,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * How a [sourceWidth] x [sourceHeight] picture becomes a cover: scaled to fill [width] x [height] and cut evenly on
 * both sides when [crop], otherwise scaled to fit inside. Null when there is nothing sensible to scale to (no size,
 * or a strip so long and thin that filling the cover would make it enormous).
 */
internal fun coverCut(sourceWidth: Int, sourceHeight: Int, width: Int, height: Int, crop: Boolean): CoverCut? {
    if (minOf(sourceWidth, sourceHeight, width, height) <= 0) return null
    val across = width.toDouble() / sourceWidth
    val down = height.toDouble() / sourceHeight
    if (!crop) {
        val scale = min(across, down)
        val fittedWidth = (sourceWidth * scale).toInt().coerceIn(1, width)
        val fittedHeight = (sourceHeight * scale).toInt().coerceIn(1, height)
        return CoverCut(fittedWidth, fittedHeight, 0, 0, fittedWidth, fittedHeight)
    }
    val scale = max(across, down)
    val scaledWidth = ceil(sourceWidth * scale).coerceAtLeast(width.toDouble())
    val scaledHeight = ceil(sourceHeight * scale).coerceAtLeast(height.toDouble())
    if (scaledWidth * scaledHeight > LARGEST_SCALED_PIXELS) return null
    return CoverCut(
        scaledWidth = scaledWidth.toInt(),
        scaledHeight = scaledHeight.toInt(),
        left = (scaledWidth.toInt() - width) / 2,
        top = (scaledHeight.toInt() - height) / 2,
        width = width,
        height = height,
    )
}

private const val LARGEST_SCALED_PIXELS = 16_000_000.0

/** How many times smaller (1, 2, 4, 8...) a picture can be read and still be at least as large as [cut] needs. */
internal fun halvings(sourceWidth: Int, sourceHeight: Int, cut: CoverCut): Int {
    var smaller = 1
    while (sourceWidth / (smaller * 2) >= cut.scaledWidth && sourceHeight / (smaller * 2) >= cut.scaledHeight) {
        smaller *= 2
    }
    return smaller
}
