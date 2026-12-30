package snd.komelia.image.panels

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A page of 0xRRGGBB pixels in another size, red, green and blue one after another, 0 to 1.
 * A true average: a pixel on the line between two goes to both by its share, or hair-thin gutters are lost.
 */
internal fun shrunk(pixels: IntArray, width: Int, height: Int, newWidth: Int, newHeight: Int): FloatArray {
    val columns = ColumnShares(width, newWidth)
    val row = FloatArray(3 * newWidth)
    val output = FloatArray(3 * newWidth * newHeight)
    val scale = height.toDouble() / newHeight
    for (sourceY in 0 until height) {
        columns.average(pixels, sourceY * width, row)
        var y = max(0, (sourceY / scale).toInt() - 1)
        while (y < newHeight && y * scale < sourceY + 1) {
            val share = min(sourceY + 1.0, (y + 1) * scale) - max(sourceY.toDouble(), y * scale)
            if (share > 0) {
                val factor = (share / scale / 255).toFloat()
                for (color in 0 until 3) {
                    addScaled(output, (color * newHeight + y) * newWidth, row, color * newWidth, factor, newWidth)
                }
            }
            y++
        }
    }
    return output
}

/** Which source columns make up each of the new ones, and by what share the outermost two count. */
private class ColumnShares(sourceWidth: Int, private val width: Int) {
    private val scale = sourceWidth.toDouble() / width
    private val inverse = (1 / scale).toFloat()
    private val first = IntArray(width)
    private val last = IntArray(width)
    private val firstShare = FloatArray(width)
    private val lastShare = FloatArray(width)

    init {
        for (x in 0 until width) {
            val start = x * scale
            val end = min(sourceWidth.toDouble(), (x + 1) * scale)
            first[x] = start.toInt()
            last[x] = min(sourceWidth - 1, ceil(end).toInt() - 1)
            firstShare[x] = (min(end, first[x] + 1.0) - start).toFloat()
            lastShare[x] = (end - last[x]).toFloat()
        }
    }

    fun average(pixels: IntArray, rowStart: Int, output: FloatArray) {
        for (x in 0 until width) {
            val from = first[x]
            val to = last[x]
            var pixel = pixels[rowStart + from]
            var share = if (from == to) scale.toFloat() else firstShare[x]
            var red = share * (pixel shr 16 and 255)
            var green = share * (pixel shr 8 and 255)
            var blue = share * (pixel and 255)
            if (to > from) {
                var redSum = 0
                var greenSum = 0
                var blueSum = 0
                for (i in from + 1 until to) {
                    pixel = pixels[rowStart + i]
                    redSum += pixel shr 16 and 255
                    greenSum += pixel shr 8 and 255
                    blueSum += pixel and 255
                }
                pixel = pixels[rowStart + to]
                share = lastShare[x]
                red += redSum + share * (pixel shr 16 and 255)
                green += greenSum + share * (pixel shr 8 and 255)
                blue += blueSum + share * (pixel and 255)
            }
            output[x] = red * inverse
            output[width + x] = green * inverse
            output[2 * width + x] = blue * inverse
        }
    }
}
