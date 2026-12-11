// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The least room kept between the bud in the middle and what is either side of it. */
private val SIDE_GAP = 12.dp

/** At the row's end, the room between the bud and what comes before it, as between the row's other buttons. */
private val END_GAP = 8.dp

/**
 * fork: a screen's title row with the bud in its middle (the user, 10 Dec): the same place on every screen, whatever
 * the title. [start] (the title, a back arrow, chips) gets the left half and [end] (the library pill, the menu) the
 * right half, each short of the bud by a gap: a long title stops with "…" (or wraps) rather than running under it.
 * With [titleMayPushBud] (the user, 10 Dec: Settings pages, whose title is all they have) a title too long for its
 * half moves the bud right, as far as it needs and no further, rather than losing its end ("Downloa…"). The middle is
 * the middle of the whole row, [startInset] and [endInset] (the page's margins) included, so give the row the full
 * width and its margins here rather than as padding. Whatever has a weight in [start] should not fill (fill = false),
 * or it takes all its room and leaves none to tell how wide it really is. With [budAtEnd] (the user, 10 Dec: a
 * trial on Home) the bud is at the row's right end instead, after [end], and [start] has all the room left.
 */
@Composable
fun BudCentredRow(
    modifier: Modifier = Modifier,
    startInset: Dp = 0.dp,
    endInset: Dp = 0.dp,
    refreshing: Boolean = false,
    refreshingDescription: String? = null,
    titleMayPushBud: Boolean = false,
    budAtEnd: Boolean = false,
    end: @Composable RowScope.() -> Unit = {},
    start: @Composable RowScope.() -> Unit,
) {
    Layout(
        contents = listOf(
            { Row(verticalAlignment = Alignment.CenterVertically, content = start) },
            { StatusBud(refreshing = refreshing, refreshingDescription = refreshingDescription, centred = true) },
            { Row(verticalAlignment = Alignment.CenterVertically, content = end) },
        ),
        modifier = modifier,
    ) { (startPart, budPart, endPart), constraints ->
        // a row given no width of its own (it should always have one) is as wide as what is in it
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bud = budPart.first().measure(loose)
        val startGap = startInset.roundToPx()
        val endGap = endInset.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth
        else startGap + endGap + bud.width + 2 * SIDE_GAP.roundToPx()
        // with no bud (a screen with no status and nothing under way) each side may come up to the middle
        val gap = if (bud.width > 0) SIDE_GAP.roundToPx() else 0
        val half = (width - bud.width) / 2 - gap
        val endRoom = (half - endGap).coerceAtLeast(0)
        val sideConstraints = { room: Int -> Constraints(maxWidth = room, maxHeight = constraints.maxHeight) }
        if (budAtEnd) return@Layout endLayout(
            width, constraints, startGap, endGap, bud, endPart.first(), startPart.first(), sideConstraints,
        )
        val endPlaced = endPart.first().measure(sideConstraints(endRoom))
        // pushing: everything left of what is at the end, the bud and its gaps
        val startRoom =
            if (titleMayPushBud) width - startGap - endGap - endPlaced.width - bud.width - 2 * gap
            else half - startGap
        val startPlaced = startPart.first().measure(sideConstraints(startRoom.coerceAtLeast(0)))
        val height = maxOf(bud.height, endPlaced.height, startPlaced.height).coerceAtLeast(constraints.minHeight)
        // in the middle, unless the start reaches past it (only when it may push)
        val budX = maxOf((width - bud.width) / 2, startGap + startPlaced.width + gap)
        layout(width, height) {
            startPlaced.placeRelative(startGap, (height - startPlaced.height) / 2)
            bud.placeRelative(budX, (height - bud.height) / 2)
            endPlaced.placeRelative(width - endGap - endPlaced.width, (height - endPlaced.height) / 2)
        }
    }
}

/** [BudCentredRow] with the bud at the right end: [start] | ... | [end] [bud]. */
private fun MeasureScope.endLayout(
    width: Int,
    constraints: Constraints,
    startGap: Int,
    endGap: Int,
    bud: Placeable,
    endPart: Measurable,
    startPart: Measurable,
    sideConstraints: (Int) -> Constraints,
): MeasureResult {
    val gap = if (bud.width > 0) END_GAP.roundToPx() else 0
    val budX = width - endGap - bud.width
    // what is at the end has up to half the row, the bud included
    val endRoom = (width - startGap - endGap) / 2 - bud.width - gap
    val endPlaced = endPart.measure(sideConstraints(endRoom.coerceAtLeast(0)))
    val endX = budX - gap - endPlaced.width
    val startPlaced = startPart.measure(sideConstraints((endX - SIDE_GAP.roundToPx() - startGap).coerceAtLeast(0)))
    val height = maxOf(bud.height, endPlaced.height, startPlaced.height).coerceAtLeast(constraints.minHeight)
    return layout(width, height) {
        startPlaced.placeRelative(startGap, (height - startPlaced.height) / 2)
        endPlaced.placeRelative(endX, (height - endPlaced.height) / 2)
        bud.placeRelative(budX, (height - bud.height) / 2)
    }
}
