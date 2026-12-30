package snd.komelia.image.panels

import snd.komelia.image.panels.BorderNetwork.Companion.CHANNELS
import snd.komelia.image.panels.BorderNetwork.Companion.SIZE
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A place on the page, in shares of its width and height. */
internal class Spot(val x: Double, val y: Double)

/**
 * What [BorderNetwork] gets to see: the page around a box in three colors, the box itself, a spot on the panel
 * that is meant, and where the page ends. [left], [top], [width] and [height] are in shares of the page.
 */
internal class PageCutout(
    val values: FloatArray, val left: Double, val top: Double, val width: Double, val height: Double,
) {
    /** Where one of a box's sides (left, top, right, bottom) is across the cutout, 0 to 1. */
    fun placeOf(side: Int, position: Double) = (position - start(side)) / length(side)

    fun positionOf(side: Int, place: Double) = start(side) + place * length(side)

    private fun start(side: Int) = if (side % 2 == 0) left else top
    private fun length(side: Int) = if (side % 2 == 0) width else height
}

/** The page the cutouts are taken from, no higher than [HEIGHT]. */
internal class CutoutSource(pixels: IntArray, pageWidth: Int, pageHeight: Int) {
    private val height = min(HEIGHT, pageHeight)
    private val width = if (pageHeight <= HEIGHT) pageWidth
    else max(1, (pageWidth * (HEIGHT / pageHeight.toDouble())).toInt())
    private val page = shrunk(pixels, pageWidth, pageHeight, width, height)

    /** @param around how much of the page around the box is taken in on each side, in shares of the box */
    fun cutout(box: PanelBox, spot: Spot, around: Double): PageCutout {
        val cutWidth = max(box.width, 0.04) * (1 + 2 * around)
        val cutHeight = max(box.height, 0.03) * (1 + 2 * around)
        val left = (box.left + box.right) / 2 - cutWidth / 2
        val top = (box.top + box.bottom) / 2 - cutHeight / 2
        val values = FloatArray(CHANNELS * SIZE * SIZE)

        val shrinks = max(cutWidth * width, cutHeight * height) / SIZE
        val factor = if (shrinks > 1.7) min(1.0, 1.5 / shrinks) else 1.0
        val columns = Samples(width, factor, left, cutWidth)
        val rows = Samples(height, factor, top, cutHeight)
        for (color in 0 until 3) addColor(color, columns, rows, values)
        addHints(box, spot, PageCutout(values, left, top, cutWidth, cutHeight))
        return PageCutout(values, left, top, cutWidth, cutHeight)
    }

    private fun addColor(color: Int, columns: Samples, rows: Samples, output: FloatArray) {
        val lines = Array(rows.count) { FloatArray(SIZE) }
        val averaged = FloatArray(columns.count)
        for (row in 0 until rows.count) {
            averaged.fill(0f)
            rows.forEachShare(row) { y, share ->
                columns.addAverages(page, (color * height + y) * width, share, averaged)
            }
            for (x in 0 until SIZE) lines[row][x] = columns.between(x) { averaged[it] }
        }
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            output[(color * SIZE + y) * SIZE + x] = rows.between(y) { lines[it][x] } - 0.5f
        }
    }

    private fun addHints(box: PanelBox, spot: Spot, cutout: PageCutout) {
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val placeX = (x + 0.5) / SIZE
            val placeY = (y + 0.5) / SIZE
            val pageX = cutout.positionOf(0, placeX)
            val pageY = cutout.positionOf(1, placeY)
            val at = y * SIZE + x
            val isInBox = pageX in box.left..box.right && pageY in box.top..box.bottom
            val fromSpotX = placeX - cutout.placeOf(0, spot.x)
            val fromSpotY = placeY - cutout.placeOf(1, spot.y)
            cutout.values[3 * SIZE * SIZE + at] = if (isInBox) 1f else 0f
            cutout.values[4 * SIZE * SIZE + at] =
                exp(-(fromSpotX * fromSpotX + fromSpotY * fromSpotY) / 0.002).toFloat()
            cutout.values[5 * SIZE * SIZE + at] = if (pageX in 0.0..1.0 && pageY in 0.0..1.0) 1f else 0f
        }
    }

    private companion object {
        const val HEIGHT = 1024
    }
}

/**
 * How a cutout's columns (or rows) are made from the page's: averages of the page's at a smaller size first, and only
 * those that are needed, then what lies between two of them. Beyond the page it is gray.
 */
private class Samples(pageSize: Int, factor: Double, start: Double, length: Double) {
    private val size = max(1, (pageSize * factor).roundToInt())
    private val places = DoubleArray(SIZE) { (it * length / SIZE + start) * size }
    private val first = floor(places.first()).toInt().coerceIn(0, size - 1)
    val count = (floor(places.last()).toInt() + 1).coerceIn(first, size - 1) - first + 1
    private val starts = IntArray(count) { min(pageSize - 1, ((first + it) / factor).toInt()) }
    private val shares = Array(count) { sharesOf(first + it, starts[it], pageSize, factor) }

    private fun sharesOf(cell: Int, start: Int, pageSize: Int, factor: Double): FloatArray {
        val from = min(cell / factor, pageSize - 1.0)
        val until = min((cell + 1) / factor, pageSize.toDouble())
        return FloatArray(max(1, ceil(until - 1e-9).toInt() - start)) {
            ((min(until, start + it + 1.0) - max(from, start + it.toDouble())) / (until - from)).toFloat()
        }
    }

    inline fun forEachShare(cell: Int, action: (Int, Float) -> Unit) {
        shares[cell].forEachIndexed { i, share -> action(starts[cell] + i, share) }
    }

    fun addAverages(page: FloatArray, rowStart: Int, factor: Float, output: FloatArray) {
        for (cell in output.indices) {
            val from = rowStart + starts[cell]
            val own = shares[cell]
            var sum = 0f
            for (i in own.indices) sum += own[i] * page[from + i]
            output[cell] += factor * sum
        }
    }

    /** The value at one of the cutout's places, from the two cells beside it. */
    inline fun between(place: Int, cell: (Int) -> Float): Float {
        val lower = floor(places[place]).toInt()
        val share = (places[place] - lower).toFloat()
        val before = if (lower in 0 until size) cell(lower - first) else GRAY
        val after = if (lower + 1 in 0 until size) cell(lower + 1 - first) else GRAY
        return before * (1 - share) + after * share
    }
}

private const val GRAY = 128f / 255
