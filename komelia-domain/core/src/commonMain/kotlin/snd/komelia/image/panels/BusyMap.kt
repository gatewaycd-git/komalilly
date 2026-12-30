package snd.komelia.image.panels

import snd.komelia.image.panels.PanelNetwork.Companion.PAGE_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.PAGE_WIDTH
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

    /** Whether the panels leave out so much of the page that some must be missing. */
    fun isMissedBy(panels: List<PanelBox>): Boolean {
        val isOutside = BooleanArray(isBusy.size) { true }
        for (panel in panels) {
            val columns = (panel.left * PAGE_WIDTH).toInt() until ceil(panel.right * PAGE_WIDTH).toInt()
            val rows = (panel.top * PAGE_HEIGHT).toInt() until ceil(panel.bottom * PAGE_HEIGHT).toInt()
            for (y in rows) for (x in columns) isOutside[y * PAGE_WIDTH + x] = false
        }
        val busyOutside = isBusy.indices.count { isBusy[it] && isOutside[it] }
        return isOutside.count { it } > MOST_LEFT_OUT * isOutside.size ||
                busyOutside > MOST_BUSY_LEFT_OUT * isBusy.count { it }
    }

    private companion object {
        const val EMPTY = 0.012
        const val MOST_LEFT_OUT = 0.4
        const val MOST_BUSY_LEFT_OUT = 0.15
    }
}
