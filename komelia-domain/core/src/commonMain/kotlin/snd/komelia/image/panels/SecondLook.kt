package snd.komelia.image.panels

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import snd.komelia.image.panels.BorderNetwork.Companion.PLACES
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_WIDTH
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Looks at each found box again, close up, and moves the sides that are not on their panel's border. */
internal class SecondLook(private val network: BorderNetwork, private val page: CutoutSource) {

    private class Question(val box: PanelBox, val spot: Spot)

    suspend fun corrected(panels: List<PanelBox>): List<PanelBox> =
        distinct(answersTo(questionsOn(panels), isLast = false)).map { it.grown(MARGIN) }

    /** The second and last time: what is left over of a box that became much smaller is looked at too. */
    suspend fun finished(panels: List<PanelBox>): List<PanelBox> {
        val questions = questionsOn(panels)
        val corrected = answersTo(questions, isLast = true)
        val panels = distinct(corrected + rests(questions.map { it.box }, corrected))
        return panels.map { it.grownUpTo(panels) }
    }

    /**
     * With some room around it, but not onto the panel beside it: both end in the middle of the gutter, also when they
     * overlap a little. More than that, and one lies on the other.
     */
    private fun PanelBox.grownUpTo(others: List<PanelBox>): PanelBox {
        val sides = DoubleArray(4) { grown(LAST_MARGIN).side(it) }
        for (other in others) for (side in 0 until 4) {
            if (other === this || !isBeside(other, side)) continue
            val outward = if (side < 2) -1 else 1
            val gap = (other.side((side + 2) % 4) - side(side)) * outward
            val goesOn = (other.side(side) - side(side)) * outward
            if (goesOn < GUTTER || gap < -GUTTER) continue
            val end = side(side) + outward * gap / 2
            sides[side] = if (side < 2) max(sides[side], end) else min(sides[side], end)
        }
        return sides.toBox()
    }

    private fun PanelBox.isBeside(other: PanelBox, side: Int): Boolean =
        if (side % 2 == 0) min(bottom, other.bottom) - max(top, other.top) > GUTTER
        else min(right, other.right) - max(left, other.left) > GUTTER

    private fun questionsOn(panels: List<PanelBox>): List<Question> {
        val boxes = panels.map { it.withoutMargin() }
        return boxes.zip(spotsOn(boxes), ::Question)
    }

    /** Side by side, on as many of the processor's cores as there are. */
    private suspend fun answersTo(questions: List<Question>, isLast: Boolean): List<PanelBox> =
        coroutineScope { questions.map { async { look(it, CLEARLY_LIKELIER, isLast) } }.awaitAll() }

    private fun rests(boxes: List<PanelBox>, corrected: List<PanelBox>): List<PanelBox> {
        val found = mutableListOf<PanelBox>()
        for ((box, smaller) in boxes.zip(corrected)) {
            if (smaller.area > 0.8 * box.area) continue
            val taken = (corrected + found).map { it.unlimited(0.01) }
            val free = BooleanArray(MAP_WIDTH * MAP_HEIGHT) { at -> box.holds(at) && taken.none { it.holds(at) } }
            val points = free.indices.filter { free[it] }
            if (points.size < 0.012 * free.size) continue
            val rest = PanelBox(
                points.minOf { mapX(it) }, points.minOf { mapY(it) },
                points.maxOf { mapX(it) }, points.maxOf { mapY(it) },
            )
            if (rest.width < 0.05 || rest.height < 0.04) continue
            val panel = look(Question(rest, spotInside(free) ?: rest.center()), leastGain = 0.0, isLast = false)
            if ((corrected + found).all { it.likeness(panel) < 0.3 }) found.add(panel)
        }
        return found
    }

    /**
     * The box with the sides moved that are likelier elsewhere, by more than [leastGain] (a logarithm).
     * @param isLast small corrections are made as well
     */
    private fun look(question: Question, leastGain: Double, isLast: Boolean): PanelBox {
        val box = question.box
        val cutout = page.cutout(box, question.spot, AROUND)
        val borders = network.borders(cutout.values)
        val moved = DoubleArray(4) { side ->
            val old = box.side(side)
            val chances = borders[side]
            val best = chances.indices.maxBy { chances[it] }
            val before = (cutout.placeOf(side, old) * PLACES).toInt().coerceIn(0, PLACES - 1)
            val gain = ln(chances.near(best) / chances.near(before))
            val new = cutout.positionOf(side, chances.centerNear(best))
            val isMoved = if (abs(new - old) > SMALL_CORRECTION) gain > leastGain else isLast
            (if (isMoved) new else old).coerceIn(0.0, 1.0)
        }
        return moved.toBox().takeIf { it.width > 0.03 && it.height > 0.02 } ?: box
    }

    /** The readings leave some room around a panel. At the page's edge there is none. */
    private fun PanelBox.withoutMargin(): PanelBox {
        val inner = if (width > 0.09 && height > 0.09) grown(-MARGIN) else this
        return PanelBox(
            left = if (left > 0) inner.left else 0.0,
            top = if (top > 0) inner.top else 0.0,
            right = if (right < 1) inner.right else 1.0,
            bottom = if (bottom < 1) inner.bottom else 1.0,
        )
    }

    private companion object {
        const val AROUND = 0.3
        const val CLEARLY_LIKELIER = 0.7
        const val SMALL_CORRECTION = 0.012
        const val MARGIN = 0.03
        const val LAST_MARGIN = 0.02
        const val GUTTER = 0.02
    }
}

private fun FloatArray.near(at: Int): Double {
    var sum = 1e-4
    for (i in max(0, at - 1)..min(size - 1, at + 1)) sum += this[i]
    return sum
}

/** The place, 0 to 1, around which the chances next to [at] lie. */
private fun FloatArray.centerNear(at: Int): Double {
    var sum = 0.0
    var weighted = 0.0
    for (i in max(0, at - 2)..min(size - 1, at + 2)) {
        sum += this[i]
        weighted += (i + 0.5) * this[i]
    }
    return weighted / sum / size
}

private fun PanelBox.side(side: Int) = when (side) {
    0 -> left
    1 -> top
    2 -> right
    else -> bottom
}

private fun DoubleArray.toBox() = PanelBox(this[0], this[1], this[2], this[3])

/** Larger on every side, also beyond the page. */
private fun PanelBox.unlimited(margin: Double) = PanelBox(left - margin, top - margin, right + margin, bottom + margin)
private fun PanelBox.center() = Spot((left + right) / 2, (top + bottom) / 2)
private fun PanelBox.holds(at: Int) = mapX(at) in left..right && mapY(at) in top..bottom

private fun mapX(at: Int) = (at % MAP_WIDTH + 0.5) / MAP_WIDTH
private fun mapY(at: Int) = (at / MAP_WIDTH + 0.5) / MAP_HEIGHT

/** Without boxes that are nearly the same as a larger one. */
private fun distinct(boxes: List<PanelBox>): List<PanelBox> {
    val kept = mutableListOf<PanelBox>()
    for (box in boxes.sortedByDescending { it.area }) if (kept.all { it.likeness(box) < 0.6 }) kept.add(box)
    return kept
}

/** For each box a spot that is on its panel and not on one that lies on it. */
private fun spotsOn(boxes: List<PanelBox>): List<Spot> {
    val owners = IntArray(MAP_WIDTH * MAP_HEIGHT) { -1 }
    for (i in boxes.indices.sortedByDescending { boxes[it].area }) {
        for (at in owners.indices) if (boxes[i].holds(at)) owners[at] = i
    }
    return boxes.mapIndexed { i, box ->
        spotInside(BooleanArray(owners.size) { owners[it] == i }) ?: box.center()
    }
}

/** Well inside the area, near its middle; none in an empty one. */
private fun spotInside(area: BooleanArray): Spot? {
    val points = area.indices.filter { area[it] }
    if (points.isEmpty()) return null
    val depths = depthsIn(area)
    val deepest = points.maxOf { depths[it] }
    val middleX = points.sumOf { it % MAP_WIDTH } / points.size.toDouble()
    val middleY = points.sumOf { it / MAP_WIDTH } / points.size.toDouble()
    val spot = points.filter { depths[it] >= 0.7f * deepest }.minBy {
        val x = it % MAP_WIDTH - middleX
        val y = it / MAP_WIDTH - middleY
        x * x + y * y
    }
    return Spot(mapX(spot), mapY(spot))
}

/** How far each point of the area is from its rim, about. Beyond the map is outside. */
private fun depthsIn(area: BooleanArray): FloatArray {
    val stride = MAP_WIDTH + 2
    val depths = FloatArray(stride * (MAP_HEIGHT + 2))
    for (at in area.indices) if (area[at]) depths[(at / MAP_WIDTH + 1) * stride + at % MAP_WIDTH + 1] = 1e6f
    fun lower(at: Int, direction: Int) {
        if (depths[at] == 0f) return
        val beside = min(depths[at - direction], depths[at - direction * stride]) + 0.955f
        val across = min(depths[at - direction * (stride + 1)], depths[at - direction * (stride - 1)]) + 1.3693f
        depths[at] = min(depths[at], min(beside, across))
    }
    for (at in stride + 1 until depths.size - stride - 1) lower(at, 1)
    for (at in depths.size - stride - 2 downTo stride + 1) lower(at, -1)
    return FloatArray(area.size) { depths[(it / MAP_WIDTH + 1) * stride + it % MAP_WIDTH + 1] }
}
