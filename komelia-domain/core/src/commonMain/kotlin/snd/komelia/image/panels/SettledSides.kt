package snd.komelia.image.panels

import kotlin.math.abs

/**
 * The second look knows best where a side is, but now and then it is far off and cuts a panel short. So each side has
 * three opinions: the second look's, the one of the reading it started from, and the one of the page cut along its
 * gutters. The middle one is taken, which leaves out the one that is far off, whichever it is.
 */
internal class SettledSides(startedFrom: List<PanelBox>, cutAlongGutters: List<PanelBox>) {
    private val startedFrom = startedFrom.map { it.grown(-SPARE_MARGIN) }
    private val cutAlongGutters = cutAlongGutters.map { it.grown(-SPARE_MARGIN) }

    fun of(panels: List<PanelBox>): List<PanelBox> {
        if (startedFrom.isEmpty() || cutAlongGutters.isEmpty()) return panels
        return panels.map { settled(it, panels - it) }
    }

    private fun settled(panel: PanelBox, others: List<PanelBox>): PanelBox {
        val started = startedFrom.maxBy { it.likeness(panel) }
        val cut = cutAlongGutters.maxBy { it.likeness(panel) }
        val isSamePanel = minOf(started.likeness(panel), cut.likeness(panel), started.likeness(cut)) > SAME_PANEL
        if (!isSamePanel) return panel

        val sides = DoubleArray(4) { side ->
            val now = panel.side(side)
            val middle = listOf(now, started.side(side), cut.side(side)).sorted()[1]
            val isOutward = if (side < 2) middle < now else middle > now
            when {
                abs(middle - now) <= SMALL_DIFFERENCE -> now
                isOutward && panel.groundGained(side, middle).isMostlyIn(others) -> now
                else -> middle
            }
        }
        return sides.toBox()
    }

    /** What is added to the panel when one side goes outward. */
    private fun PanelBox.groundGained(side: Int, to: Double): PanelBox = when (side) {
        0 -> copy(left = to, right = left)
        1 -> copy(top = to, bottom = top)
        2 -> copy(left = right, right = to)
        else -> copy(top = bottom, bottom = to)
    }

    private fun PanelBox.isMostlyIn(others: List<PanelBox>): Boolean {
        val covered = (0 until POINTS * POINTS).count { at ->
            val x = left + width * (at % POINTS) / (POINTS - 1)
            val y = top + height * (at / POINTS) / (POINTS - 1)
            others.any { x in it.left..it.right && y in it.top..it.bottom }
        }
        return covered > MOSTLY * POINTS * POINTS
    }

    private companion object {
        /** The readings leave this much more room around a panel than the second look does. */
        const val SPARE_MARGIN = 0.01
        const val SAME_PANEL = 0.3
        const val SMALL_DIFFERENCE = 0.012
        const val MOSTLY = 0.7
        const val POINTS = 24
    }
}
