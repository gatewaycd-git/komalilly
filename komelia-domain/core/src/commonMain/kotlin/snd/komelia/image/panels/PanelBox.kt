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

    fun around(other: PanelBox) = PanelBox(
        min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom)
    )
}

/** One box over most of the page says no more than the page itself. */
internal fun List<PanelBox>.isWholePage() = size == 1 && first().width * first().height > 0.6
