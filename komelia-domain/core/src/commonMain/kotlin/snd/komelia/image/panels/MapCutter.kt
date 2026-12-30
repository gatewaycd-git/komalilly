package snd.komelia.image.panels

import snd.komelia.image.panels.PanelNetwork.Companion.MAP_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_WIDTH
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** How clear a gutter must be to cut along it: on average, and in its weakest fifth. */
internal enum class CutLimits(val average: Double, val weakest: Double) {
    SIDE_BY_SIDE(0.7, 0.45),
    SIDE_BY_SIDE_EAGER(0.55, 0.35),
    SIDE_BY_SIDE_CAREFUL(0.85, 0.55),

    /** Between panels that lie on others. */
    ON_TOP(0.6, 0.35),
}

/** Part of the map: a box, and which of its points belong to it (a slanted cut goes across the box). */
internal class Region(val left: Int, val top: Int, val right: Int, val bottom: Int, val mask: BooleanArray) {
    val width get() = right - left
    val height get() = bottom - top

    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

internal class Extent {
    var left = MAP_WIDTH
        private set
    var top = MAP_HEIGHT
        private set
    private var right = -1
    private var bottom = -1

    /** The first column and row after it. */
    val rightEnd get() = right + 1
    val bottomEnd get() = bottom + 1
    val area get() = (right + 1 - left) * (bottom + 1 - top).toDouble()

    fun add(x: Int, y: Int) {
        left = min(left, x)
        top = min(top, y)
        right = max(right, x)
        bottom = max(bottom, y)
    }

    fun overlap(other: Extent): Double =
        max(0, min(right, other.right) + 1 - max(left, other.left)) *
                max(0, min(bottom, other.bottom) + 1 - max(top, other.top)).toDouble()

    fun toRegion(mask: BooleanArray): Region? =
        if (right < 0) null else Region(left, top, right + 1, bottom + 1, mask)
}

/** Cuts the map in two along its clearest gutter, straight or slanted, and goes on with both sides. */
internal class MapCutter(
    private val gap: FloatArray,
    private val limits: CutLimits,
    private val output: MutableList<Region>,
) {
    private class Cut(val isFlat: Boolean, val position: Int, val slant: Int, val score: Double)

    fun cut(uncut: Region, depth: Int) {
        val values = FloatArray(gap.size) { if (uncut.mask[it]) gap[it] else 1f }
        val region = withoutRim(uncut, values)
        if (region.width <= 3 || region.height <= 3) return
        val best = bestCut(values, region)
        if (best == null || depth > 10) {
            output.add(region)
            return
        }
        for (isFirst in listOf(true, false)) side(region, best, isFirst)?.let { cut(it, depth + 1) }
    }

    private fun withoutRim(region: Region, values: FloatArray): Region {
        var left = region.left
        var top = region.top
        var right = region.right
        var bottom = region.bottom
        while (right - left > 2 && bottom - top > 2) {
            val sums = DoubleArray(4)
            for (x in left until right) {
                sums[0] += values[top * MAP_WIDTH + x]
                sums[1] += values[(bottom - 1) * MAP_WIDTH + x]
            }
            for (y in top until bottom) {
                sums[2] += values[y * MAP_WIDTH + left]
                sums[3] += values[y * MAP_WIDTH + right - 1]
            }
            val sides = DoubleArray(4) { sums[it] / if (it < 2) right - left else bottom - top }
            val emptiest = sides.indices.maxBy { sides[it] }
            if (sides[emptiest] < EMPTY_SIDE) break
            when (emptiest) {
                0 -> top++
                1 -> bottom--
                2 -> left++
                else -> right--
            }
        }
        return Region(left, top, right, bottom, region.mask)
    }

    private fun bestCut(values: FloatArray, region: Region): Cut? {
        val flat = bestCut(values, region, isFlat = true, best = null)
        return bestCut(values, region, isFlat = false, best = flat)
    }

    @Suppress("CyclomaticComplexMethod")
    private fun bestCut(values: FloatArray, region: Region, isFlat: Boolean, best: Cut?): Cut? {
        var found = best
        val depth = if (isFlat) region.height else region.width
        val length = if (isFlat) region.width else region.height
        val smallest = max(3, (if (isFlat) 0.045 * MAP_HEIGHT else 0.07 * MAP_WIDTH).toInt())
        if (depth < 2 * smallest) return found
        val turned = FloatArray(depth * length)
        for (p in 0 until depth) for (i in 0 until length) {
            turned[p * length + i] = if (isFlat) values[(region.top + p) * MAP_WIDTH + region.left + i]
            else values[(region.top + i) * MAP_WIDTH + region.left + p]
        }
        val steepest = (length * 0.22).toInt()
        val fifth = max(2, length / 5)
        val offsets = IntArray(length)
        val sums = FloatArray(length + 1)
        val step = if (length < 50) 1 else 2
        // a straight cut is always among them
        val slants = steepest / step
        for (slant in -slants * step..slants * step step step) {
            for (i in 0 until length) offsets[i] = round(slant * (i.toDouble() / (length - 1) - 0.5)).toInt()
            val from = -min(0, offsets.min())
            val until = depth - max(0, offsets.max())
            if (until - from < 3) continue
            for (position in max(from, smallest)..min(until - 1, depth - smallest)) {
                var sum = 0f
                for (i in 0 until length) {
                    sum += turned[(position + offsets[i]) * length + i]
                    sums[i + 1] = sum
                }
                val average = (sum / length).toDouble()
                if (average < limits.average) continue
                val weakest = weakestStretch(sums, length, fifth)
                if (weakest < limits.weakest) continue
                val score = average + 0.3 * weakest - abs(slant) / length.toDouble() * 0.35 +
                        if (isFlat) 0.03 else 0.0
                if (found == null || score > found.score) found = Cut(isFlat, position, slant, score)
            }
        }
        return found
    }

    private fun weakestStretch(sums: FloatArray, length: Int, stretch: Int): Double {
        var weakest = 9.0
        for (i in 0..length - stretch) weakest = min(weakest, ((sums[i + stretch] - sums[i]) / stretch).toDouble())
        return weakest
    }

    private fun side(region: Region, cut: Cut, isFirst: Boolean): Region? {
        val mask = BooleanArray(gap.size)
        val extent = Extent()
        for (y in 0 until MAP_HEIGHT) for (x in 0 until MAP_WIDTH) {
            val at = y * MAP_WIDTH + x
            if (!region.mask[at]) continue
            val along = if (cut.isFlat) (x - region.left) / max(1, region.width - 1).toDouble()
            else (y - region.top) / max(1, region.height - 1).toDouble()
            val across = if (cut.isFlat) y - region.top else x - region.left
            if ((across < cut.position + cut.slant * (along - 0.5)) != isFirst) continue
            mask[at] = true
            if (region.contains(x, y)) extent.add(x, y)
        }
        return extent.toRegion(mask)
    }

    private companion object {
        const val EMPTY_SIDE = 0.8f
    }
}
