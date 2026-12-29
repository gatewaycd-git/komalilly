package snd.komelia.image.panels

import snd.komelia.image.panels.PanelNetwork.Companion.MAP_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_WIDTH
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Turns the network's maps into boxes: cuts along the gutters first, then parts that stand free.
 * Panels that lie on another one have a map of their own, and so has how far each side of a panel is away,
 * which tells where art goes out over its frame.
 */
internal class PanelMapReader(private val maps: FloatArray, private val busy: BusyMap) {
    private val panel = shares(PANEL_MAP)
    private val onTop = shares(ON_TOP_MAP)

    /** Where each point of the map says that its panel's left, top, right and bottom side is. */
    private val sides = List(4) { side ->
        val distances = shares(FIRST_SIDE_MAP + side)
        FloatArray(distances.size) {
            val place = if (side % 2 == 0) (it % MAP_WIDTH + 0.5f) / MAP_WIDTH else (it / MAP_WIDTH + 0.5f) / MAP_HEIGHT
            if (side < 2) place - distances[it] else place + distances[it]
        }
    }

    /**
     * @param panels rows from the top, left to right; what lies on a panel comes right after it
     * @param sureness 1 minus the best straight cut that was not taken: low when a gutter may have been missed
     */
    class Result(val panels: List<PanelBox>, val sureness: Double)

    /** No panels: show the whole page. */
    fun read(): Result {
        val gap = gapOf(panel)
        val regions = regionsOf(gap, CutLimits.SIDE_BY_SIDE)
        val lower = regions.flatMap { partsOf(it, panel, SMALLEST_PANEL) }.mapNotNull { lowerBox(it) }
        val upper = regionsOf(gapOf(onTop), CutLimits.ON_TOP)
            .flatMap { partsOf(it, onTop, SMALLEST_ON_TOP) }
            .mapNotNull { upperBox(it) }

        val top = upper.mapNotNull { busy.drawnIn(it) }.filter { it.width * it.height < LARGEST_ON_TOP }
        // no more than a rim around a panel that lies on top: that one's own frame
        val base = lower.mapNotNull { busy.drawnIn(it) }
            .filterNot { box -> top.any { box.overlap(it) > MOSTLY_COVERED * box.area } }

        val isWholePage = (top.isEmpty() && base.isWholePage()) || (base.isEmpty() && top.isWholePage())
        val panels = if (isWholePage) emptyList() else inOrder(base, top)
        return Result(panels, sureness = 1 - bestCutNotTaken(gap, regions))
    }

    private fun shares(map: Int): FloatArray {
        val size = MAP_WIDTH * MAP_HEIGHT
        return FloatArray(size) { (1 / (1 + exp(-maps[map * size + it].toDouble()))).toFloat() }
    }

    private fun gapOf(map: FloatArray) = FloatArray(map.size) { 1 - map[it] }

    private fun regionsOf(gap: FloatArray, limits: CutLimits): List<Region> {
        val regions = mutableListOf<Region>()
        MapCutter(gap, limits, regions).cut(Region(0, 0, MAP_WIDTH, MAP_HEIGHT, BooleanArray(gap.size) { true }), 0)
        return regions
    }

    private fun lowerBox(part: Part): PanelBox? {
        val visible = part.points.filter { onTop[it] < 0.5f }
        return if (visible.size < 8) null else boxOf(part, visible)
    }

    private fun upperBox(part: Part): PanelBox? {
        val average = part.points.sumOf { onTop[it].toDouble() } / part.points.size
        return if (average < SURE_ON_TOP) null else boxOf(part, part.points)
    }

    /** The box around a part. A side goes further out where the part's [visible] points say that the panel does. */
    private fun boxOf(part: Part, visible: List<Int>): PanelBox? {
        val extent = part.extentWithoutStrays()
        val left = max(0.0, extent.left / MAP_WIDTH.toDouble() - MARGIN)
        val top = max(0.0, extent.top / MAP_HEIGHT.toDouble() - MARGIN)
        val right = min(1.0, extent.rightEnd / MAP_WIDTH.toDouble() + MARGIN)
        val bottom = min(1.0, extent.bottomEnd / MAP_HEIGHT.toDouble() + MARGIN)
        val box = PanelBox(
            left = max(0.0, left - furtherOut(left - middleOf(sides[0], visible))),
            top = max(0.0, top - furtherOut(top - middleOf(sides[1], visible))),
            right = min(1.0, right + furtherOut(middleOf(sides[2], visible) - right)),
            bottom = min(1.0, bottom + furtherOut(middleOf(sides[3], visible) - bottom)),
        )
        return box.takeIf { it.width >= 0.05 && it.height >= 0.03 }
    }

    private fun furtherOut(distance: Double): Double = if (distance > 0.012) min(distance, 0.12) else 0.0

    /** What half of the points lie below and half above. */
    private fun middleOf(places: FloatArray, points: List<Int>): Double {
        val sorted = FloatArray(points.size) { places[points[it]] }
        sorted.sort()
        val half = sorted.size / 2
        return (if (sorted.size % 2 == 1) sorted[half] else (sorted[half - 1] + sorted[half]) / 2).toDouble()
    }

    private companion object {
        // the network's maps, in their order; the second one was only for its training
        const val PANEL_MAP = 0
        const val FIRST_SIDE_MAP = 2
        const val ON_TOP_MAP = 6

        /** As shares of the map. */
        const val SMALLEST_PANEL = 0.004
        const val SMALLEST_ON_TOP = 0.006
        const val LARGEST_ON_TOP = 0.75
        const val MOSTLY_COVERED = 0.85
        const val SURE_ON_TOP = 0.75
        const val MARGIN = 0.02
    }
}

private fun bestCutNotTaken(gap: FloatArray, regions: List<Region>): Double {
    var best = 0.0
    for (region in regions) for (isFlat in listOf(true, false)) {
        val depth = if (isFlat) region.height else region.width
        if (depth < 12) continue
        for (position in 5..depth - 5) best = max(best, emptiness(gap, region, isFlat, position))
    }
    return best
}

/** How clear a straight line through a region is, from 0 to 1. */
private fun emptiness(gap: FloatArray, region: Region, isFlat: Boolean, position: Int): Double {
    val length = if (isFlat) region.width else region.height
    var sum = 0.0
    for (i in 0 until length) {
        val at = if (isFlat) (region.top + position) * MAP_WIDTH + region.left + i
        else (region.top + i) * MAP_WIDTH + region.left + position
        sum += if (region.mask[at]) gap[at] else 1f
    }
    return sum / length
}

private fun inOrder(base: List<PanelBox>, top: List<PanelBox>): List<PanelBox> {
    val byRow = compareBy<PanelBox>({ round(it.top * 12) }, { it.left })
    val lower = base.sortedWith(byRow)
    val upper = top.sortedWith(byRow)
    if (lower.isEmpty()) return upper
    val liesOn = upper.groupBy { box -> lower.indices.maxBy { lower[it].overlap(box) } }
    return lower.flatMapIndexed { i, box -> listOf(box) + liesOn[i].orEmpty() }
}

/** Points of the map that belong together. */
private class Part(val points: List<Int>) {
    val extent by lazy { extentOf(points) }

    /** Only points with at least two others next to them count, if there are any. */
    fun extentWithoutStrays(): Extent {
        val isIn = BooleanArray(MAP_WIDTH * MAP_HEIGHT)
        points.forEach { isIn[it] = true }
        val solid = points.filter { countAround(isIn, it) > 2 }
        return if (solid.isEmpty()) extent else extentOf(solid)
    }

    /** With the point itself. At the rim of the map its last points count again. */
    private fun countAround(isIn: BooleanArray, at: Int): Int {
        var count = 0
        for (dy in -1..1) for (dx in -1..1) {
            val x = (at % MAP_WIDTH + dx).coerceIn(0, MAP_WIDTH - 1)
            val y = (at / MAP_WIDTH + dy).coerceIn(0, MAP_HEIGHT - 1)
            if (isIn[y * MAP_WIDTH + x]) count++
        }
        return count
    }

    private fun extentOf(points: List<Int>) =
        Extent().apply { points.forEach { add(it % MAP_WIDTH, it / MAP_WIDTH) } }
}

/** What is panel in a region: in one, or in several where they stand free of each other. */
private fun partsOf(region: Region, map: FloatArray, smallest: Double): List<Part> {
    val isLeft = BooleanArray(map.size)
    val whole = mutableListOf<Int>()
    for (y in region.top until region.bottom) for (x in region.left until region.right) {
        val at = y * MAP_WIDTH + x
        if (map[at] <= 0.5f || !region.mask[at]) continue
        isLeft[at] = true
        whole.add(at)
    }
    val parts = whole.mapNotNull { if (isLeft[it]) takeConnected(it, isLeft) else null }
        .filter { it.points.size > map.size * 0.018 }
    if (parts.size > 1 && !overlapMuch(parts)) return parts
    return if (whole.size >= map.size * smallest && whole.isNotEmpty()) listOf(Part(whole)) else emptyList()
}

private fun takeConnected(start: Int, isLeft: BooleanArray): Part {
    val points = mutableListOf(start)
    isLeft[start] = false
    fun visit(at: Int) {
        if (!isLeft[at]) return
        isLeft[at] = false
        points.add(at)
    }

    var next = 0
    while (next < points.size) {
        val at = points[next++]
        val x = at % MAP_WIDTH
        if (x > 0) visit(at - 1)
        if (x < MAP_WIDTH - 1) visit(at + 1)
        if (at >= MAP_WIDTH) visit(at - MAP_WIDTH)
        if (at < isLeft.size - MAP_WIDTH) visit(at + MAP_WIDTH)
    }
    return Part(points)
}

private fun overlapMuch(parts: List<Part>): Boolean {
    var overlap = 0.0
    for (i in parts.indices) for (j in 0 until i) overlap += parts[i].extent.overlap(parts[j].extent)
    return overlap >= 0.15 * parts.sumOf { it.extent.area }
}
