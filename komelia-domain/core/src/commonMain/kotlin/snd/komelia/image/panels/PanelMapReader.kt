package snd.komelia.image.panels

import snd.komelia.image.panels.PanelNetwork.Companion.MAP_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_WIDTH
import snd.komelia.image.panels.PanelNetwork.Companion.PAGE_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.PAGE_WIDTH
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt

/** Turns the network's map into boxes: cuts along the gutters first, then parts that stand free. */
internal class PanelMapReader(map: FloatArray, private val busy: BusyMap) {
    private val panel = FloatArray(map.size) { (1 / (1 + exp(-map[it].toDouble()))).toFloat() }
    private val gap = FloatArray(map.size) { 1 - panel[it] }

    /** @param sureness 1 minus the best straight cut that was not taken: low when a gutter may have been missed */
    class Result(val panels: List<PanelBox>, val sureness: Double)

    /** No panels: show the whole page. */
    fun read(limits: CutLimits): Result {
        val regions = mutableListOf<Region>()
        MapCutter(gap, limits, regions).cut(Region(0, 0, MAP_WIDTH, MAP_HEIGHT, BooleanArray(gap.size) { true }), 0)
        val sureness = 1 - bestCutNotTaken(regions)
        val boxes = regions.flatMap { boxesIn(it) }
        val panels = if (boxes.isWholePage()) emptyList() else boxes.mapNotNull { busy.drawnIn(it) }
        return Result(if (panels.isWholePage()) emptyList() else panels, sureness)
    }

    private fun bestCutNotTaken(regions: List<Region>): Double {
        var best = 0.0
        for (region in regions) for (isFlat in listOf(true, false)) {
            val depth = if (isFlat) region.height else region.width
            if (depth < 12) continue
            for (position in 5..depth - 5) best = max(best, emptiness(region, isFlat, position))
        }
        return best
    }

    /** How clear a straight line through a region is, from 0 to 1. */
    private fun emptiness(region: Region, isFlat: Boolean, position: Int): Double {
        val length = if (isFlat) region.width else region.height
        var sum = 0.0
        for (i in 0 until length) {
            val at = if (isFlat) (region.top + position) * MAP_WIDTH + region.left + i
            else (region.top + i) * MAP_WIDTH + region.left + position
            sum += if (region.mask[at]) gap[at] else 1f
        }
        return sum / length
    }

    private fun boxesIn(region: Region): List<PanelBox> {
        val whole = Extent()
        val parts = mutableListOf<Extent>()
        val seen = BooleanArray(panel.size)
        val queue = IntArray(panel.size)
        for (y in region.top until region.bottom) for (x in region.left until region.right) {
            val at = y * MAP_WIDTH + x
            if (!isPanel(region, at)) continue
            whole.add(x, y)
            if (seen[at]) continue
            val part = connectedPart(region, at, seen, queue)
            if (part.count > MAP_HEIGHT * MAP_WIDTH * 0.018) parts.add(part)
        }
        val stands = if (parts.size > 1 && !overlapMuch(parts)) parts else listOf(whole)
        return stands.mapNotNull { it.toPanelBox() }
    }

    private fun isPanel(region: Region, at: Int) = panel[at] > 0.5f && region.mask[at]

    private fun connectedPart(region: Region, start: Int, seen: BooleanArray, queue: IntArray): Extent {
        val part = Extent()
        var next = 0
        var end = 0
        fun visit(x: Int, y: Int) {
            if (!region.contains(x, y)) return
            val at = y * MAP_WIDTH + x
            if (seen[at] || !isPanel(region, at)) return
            seen[at] = true
            queue[end++] = at
        }
        visit(start % MAP_WIDTH, start / MAP_WIDTH)
        while (next < end) {
            val at = queue[next++]
            val x = at % MAP_WIDTH
            val y = at / MAP_WIDTH
            part.add(x, y)
            visit(x + 1, y)
            visit(x - 1, y)
            visit(x, y + 1)
            visit(x, y - 1)
        }
        return part
    }

    private fun overlapMuch(parts: List<Extent>): Boolean {
        var overlap = 0.0
        for (i in parts.indices) for (j in 0 until i) overlap += parts[i].overlap(parts[j])
        return overlap >= 0.15 * parts.sumOf { it.area }
    }
}

/** How clear a gutter must be to cut along it: on average, and in its weakest fifth. */
internal enum class CutLimits(val average: Float, val weakest: Float) {
    STRICT(0.75f, 0.45f),

    /** For when the gutter finder has a say too. */
    LOOSE(0.55f, 0.35f),
}

/** Part of the map: a box, and which of its points belong to it (a slanted cut goes across the box). */
internal class Region(val left: Int, val top: Int, val right: Int, val bottom: Int, val mask: BooleanArray) {
    val width get() = right - left
    val height get() = bottom - top

    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

private class Extent {
    private var left = MAP_WIDTH
    private var top = MAP_HEIGHT
    private var right = -1
    private var bottom = -1
    var count = 0
        private set
    val area get() = (right + 1 - left) * (bottom + 1 - top).toDouble()

    fun add(x: Int, y: Int) {
        left = min(left, x)
        top = min(top, y)
        right = max(right, x)
        bottom = max(bottom, y)
        count++
    }

    fun overlap(other: Extent): Double =
        max(0, min(right, other.right) + 1 - max(left, other.left)) *
                max(0, min(bottom, other.bottom) + 1 - max(top, other.top)).toDouble()

    fun toPanelBox(): PanelBox? {
        if (count < MAP_HEIGHT * MAP_WIDTH * 0.004) return null
        val margin = 0.013
        val box = PanelBox(
            left = max(0.0, left / MAP_WIDTH.toDouble() - margin),
            top = max(0.0, top / MAP_HEIGHT.toDouble() - margin),
            right = min(1.0, (right + 1) / MAP_WIDTH.toDouble() + margin),
            bottom = min(1.0, (bottom + 1) / MAP_HEIGHT.toDouble() + margin),
        )
        return box.takeIf { it.width >= 0.05 && it.height >= 0.03 }
    }

    fun toRegion(mask: BooleanArray): Region? =
        if (right < 0) null else Region(left, top, right + 1, bottom + 1, mask)
}

/** Cuts the map in two along its clearest gutter, straight or slanted, and goes on with both sides. */
private class MapCutter(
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
        for (slant in -steepest..steepest step if (length < 50) 1 else 2) {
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

/** Where there is something to see on the page at the network's size: colors change from one pixel to the next. */
internal class BusyMap(page: FloatArray) {
    private val isBusy = BooleanArray(PAGE_WIDTH * PAGE_HEIGHT)

    init {
        val levels = IntArray(page.size) { (page[it] * 255).roundToInt() }
        for (y in 0 until PAGE_HEIGHT) for (x in 0 until PAGE_WIDTH) {
            isBusy[y * PAGE_WIDTH + x] = (0 until 3).any { contrast(levels, it * PAGE_HEIGHT, x, y) > 40 }
        }
    }

    private fun contrast(levels: IntArray, firstRow: Int, x: Int, y: Int): Int {
        var darkest = 255
        var lightest = 0
        for (j in max(0, y - 1)..min(PAGE_HEIGHT - 1, y + 1)) for (i in max(0, x - 1)..min(PAGE_WIDTH - 1, x + 1)) {
            val level = levels[(firstRow + j) * PAGE_WIDTH + i]
            darkest = min(darkest, level)
            lightest = max(lightest, level)
        }
        return lightest - darkest
    }

    private fun share(left: Int, top: Int, right: Int, bottom: Int): Double {
        var count = 0
        for (y in top until bottom) for (x in left until right) if (isBusy[y * PAGE_WIDTH + x]) count++
        return count / ((right - left) * (bottom - top)).toDouble()
    }

    /** The box drawn in to where there is something to see; null for a bit of margin. */
    @Suppress("CyclomaticComplexMethod")
    fun drawnIn(box: PanelBox): PanelBox? {
        var left = (box.left * PAGE_WIDTH).toInt()
        var top = (box.top * PAGE_HEIGHT).toInt()
        var right = ceil(box.right * PAGE_WIDTH).toInt()
        var bottom = ceil(box.bottom * PAGE_HEIGHT).toInt()
        while (right - left > 4 && bottom - top > 4) {
            val leftIsEmpty = share(left, top, left + 1, bottom) < EMPTY
            val rightIsEmpty = share(right - 1, top, right, bottom) < EMPTY
            val topIsEmpty = share(left, top, right, top + 1) < EMPTY
            val bottomIsEmpty = share(left, bottom - 1, right, bottom) < EMPTY
            if (leftIsEmpty) left++
            if (rightIsEmpty) right--
            if (topIsEmpty) top++
            if (bottomIsEmpty) bottom--
            if (listOf(leftIsEmpty, rightIsEmpty, topIsEmpty, bottomIsEmpty).none { it }) break
        }
        val drawn = PanelBox(
            left = max(box.left, (left - 2) / PAGE_WIDTH.toDouble()),
            top = max(box.top, (top - 2) / PAGE_HEIGHT.toDouble()),
            right = min(box.right, (right + 2) / PAGE_WIDTH.toDouble()),
            bottom = min(box.bottom, (bottom + 2) / PAGE_HEIGHT.toDouble()),
        )
        val filled = if (right > left && bottom > top) share(left, top, right, bottom) else 0.0
        val isTooSmall = drawn.width < 0.05 || drawn.height < 0.03 || drawn.width * drawn.height < 0.009
        val isThinAndEmpty = min(drawn.width, drawn.height) < 0.07 && filled < 0.10
        return drawn.takeUnless { isTooSmall || filled < 0.02 || isThinAndEmpty }
    }

    private companion object {
        const val EMPTY = 0.012
    }
}
