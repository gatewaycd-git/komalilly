package snd.komelia.image.panels

import kotlin.math.max
import kotlin.math.min

/** A panel's place on its page, in shares of the page's width and height (0 to 1). */
data class PanelBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = max(0.0, width) * max(0.0, height)

    fun overlap(other: PanelBox): Double =
        max(0.0, min(right, other.right) - max(left, other.left)) *
                max(0.0, min(bottom, other.bottom) - max(top, other.top))

    /** How alike two boxes are: 0 when apart, 1 when the same. */
    fun likeness(other: PanelBox): Double {
        val shared = overlap(other)
        return if (shared <= 0) 0.0 else shared / (area + other.area - shared)
    }

    /** Larger by [margin] on every side, but not beyond the page; smaller where that is negative. */
    fun grown(margin: Double) = PanelBox(
        max(0.0, left - margin), max(0.0, top - margin), min(1.0, right + margin), min(1.0, bottom + margin)
    )
}

/** One box over most of the page says no more than the page itself. */
internal fun List<PanelBox>.isWholePage() = size == 1 && first().width * first().height > 0.6

/** Left, top, right and bottom, from 0 to 3. */
internal fun PanelBox.side(side: Int) = when (side) {
    0 -> left
    1 -> top
    2 -> right
    else -> bottom
}

internal fun DoubleArray.toBox() = PanelBox(this[0], this[1], this[2], this[3])
