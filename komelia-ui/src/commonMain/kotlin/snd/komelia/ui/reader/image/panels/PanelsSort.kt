// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.panels

import androidx.compose.ui.unit.IntSize
import snd.komelia.image.ImageRect
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.PagedReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.PagedReadingDirection.RIGHT_TO_LEFT
import kotlin.math.max
import kotlin.math.min

/** How far two panels may reach past a line between them, as a part of the smaller one. */
private const val ALLOWED_OVERLAP = 0.4f

/** How much of a panel is within a larger one when it lies on it. */
private const val LIES_ON = 0.8f

/**
 * Puts the panels of a page in the order they are read in. The page is cut into rows where a line can go across between
 * its panels. Where none can, as beside a tall panel, it is cut into columns. Each part is then cut in the same way.
 */
fun sortPanels(
    panels: List<ImageRect>,
    imageSize: IntSize,
    readingDirection: PagedReadingDirection
): List<ImageRect> {
    val boxes = when (readingDirection) {
        LEFT_TO_RIGHT -> panels
        RIGHT_TO_LEFT -> panels.map { it.copy(left = imageSize.width - it.right, right = imageSize.width - it.left) }
    }
    val placed = panels.mapIndexed { i, panel ->
        val liesOnIt = boxes.filter { it.area() < boxes[i].area() && it.partWithin(boxes[i]) > LIES_ON }
        PlacedPanel(panel, largestFreePart(boxes[i], liesOnIt))
    }
    return readingOrder(placed).map { it.panel }
}

/** @param place where it counts as being: a panel with others lying on it is where most of it can be seen */
private class PlacedPanel(val panel: ImageRect, val place: ImageRect)

private class Cut(val overlap: Float, val before: List<PlacedPanel>, val after: List<PlacedPanel>) {
    val isClean = overlap <= ALLOWED_OVERLAP
}

private fun readingOrder(panels: List<PlacedPanel>): List<PlacedPanel> {
    if (panels.size < 2) return panels
    val rows = rowCuts(panels).minByOrNull { it.overlap }
    if (rows != null && rows.isClean) return readingOrder(rows.before) + readingOrder(rows.after)

    val columns = columns(panels)
    if (columns.size > 1) return columns.flatMap { readingOrder(it) }

    val leastOverlap = (listOfNotNull(rows) + columnCuts(panels)).minByOrNull { it.overlap }
    // all of them have the same middle
        ?: return panels.sortedWith(compareBy({ it.place.top }, { it.place.left }))
    return readingOrder(leastOverlap.before) + readingOrder(leastOverlap.after)
}

/** Neighboring columns stay together as long as a row goes across them, as in four small panels beside a tall one. */
private fun columns(panels: List<PlacedPanel>): List<List<PlacedPanel>> {
    val columns = mutableListOf<List<PlacedPanel>>()
    var rest = panels
    for (cut in columnCuts(panels).filter { it.isClean }) {
        columns += rest - cut.after.toSet()
        rest = cut.after
    }
    columns += rest
    return columns.fold(emptyList()) { together, column ->
        val both = together.lastOrNull().orEmpty() + column
        if (together.isNotEmpty() && rowCuts(both).any { it.isClean }) together.dropLast(1) + listOf(both)
        else together + listOf(column)
    }
}

private fun rowCuts(panels: List<PlacedPanel>) = cuts(panels, { it.top }, { it.bottom })
private fun columnCuts(panels: List<PlacedPanel>) = cuts(panels, { it.left }, { it.right })

/** Every line that parts the panels in two, from the first to the last. */
private fun cuts(panels: List<PlacedPanel>, start: (ImageRect) -> Int, end: (ImageRect) -> Int): List<Cut> {
    fun middle(panel: PlacedPanel) = start(panel.place) + end(panel.place)
    fun overlap(before: ImageRect, after: ImageRect): Float {
        val common = end(before) - max(start(before), start(after))
        val smaller = min(end(before) - start(before), end(after) - start(after))
        return max(common, 0).toFloat() / max(smaller, 1)
    }

    val sorted = panels.sortedBy { middle(it) }
    return (1 until sorted.size)
        .filter { middle(sorted[it - 1]) < middle(sorted[it]) }
        .map { count ->
            val before = sorted.take(count)
            val after = sorted.drop(count)
            Cut(before.maxOf { a -> after.maxOf { b -> overlap(a.place, b.place) } }, before, after)
        }
}

private fun largestFreePart(panel: ImageRect, liesOnIt: List<ImageRect>): ImageRect {
    if (liesOnIt.isEmpty()) return panel
    val heights = (liesOnIt.flatMap { listOf(it.top, it.bottom) } + panel.top + panel.bottom)
        .filter { it in panel.top..panel.bottom }.distinct().sorted()
    val parts = heights.flatMapIndexed { i, top ->
        heights.drop(i + 1).flatMap { bottom ->
            freeWidths(panel, liesOnIt.filter { it.top < bottom && it.bottom > top })
                .map { (left, right) -> ImageRect(left = left, top = top, right = right, bottom = bottom) }
        }
    }
    return parts.maxByOrNull { it.area() } ?: panel
}

/** What is left of the panel's width beside the ones in the way, from left to right. */
private fun freeWidths(panel: ImageRect, inTheWay: List<ImageRect>): List<Pair<Int, Int>> {
    val free = mutableListOf<Pair<Int, Int>>()
    var left = panel.left
    for (other in inTheWay.sortedBy { it.left }) {
        if (other.left > left) free += left to other.left
        left = max(left, other.right)
    }
    if (left < panel.right) free += left to panel.right
    return free
}

private fun ImageRect.area() = (right - left).toLong() * (bottom - top)

private fun ImageRect.partWithin(other: ImageRect): Float {
    val width = min(right, other.right) - max(left, other.left)
    val height = min(bottom, other.bottom) - max(top, other.top)
    if (width <= 0 || height <= 0) return 0f
    return (width.toLong() * height).toFloat() / area()
}
