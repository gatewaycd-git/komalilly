// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.ui.theme.LocalPageLayout

/** The room between the bud and what comes before it, as between the row's other buttons. */
private val BUD_GAP = 8.dp

/** The least room kept between the start and what is at the end. */
private val START_GAP = 12.dp

/**
 * fork: a screen's title row with the bud at its right end (the user, 10 Dec): the same place on every screen it is
 * on, the page's margin ([endInset]) from the right edge, after whatever else is at the end ([end]: the library pill,
 * the ⋮ menu), so it anchors the row and reads as a button to press. [start] (a back arrow, the title, chips) has the
 * room that is left; a title too long for it stops with "…". Give the row the full width and its margins here rather
 * than as padding.
 *
 * [secondStart] and [secondEnd] make a second row under it (Home on a phone: the chips, and Customize): [secondEnd]
 * ends right under the bud, so the right edges line up, and is as wide as [end] and the bud together when
 * [secondStart] still has its full width beside that (give what is in it a weight to fill it). It is never narrower
 * than what is in it: a library with a short name made Customize too narrow for its word. Where the two don't fit next
 * to each other (long words in another language, large text), [secondEndShort] stands in for it, in the same place.
 */
@Composable
fun BudTitleRow(
    modifier: Modifier = Modifier,
    startInset: Dp = 0.dp,
    endInset: Dp = LocalPageLayout.current.margin,
    refreshing: Boolean = false,
    refreshingDescription: String? = null,
    end: @Composable RowScope.() -> Unit = {},
    secondStart: (@Composable RowScope.() -> Unit)? = null,
    secondEnd: (@Composable RowScope.() -> Unit)? = null,
    secondEndShort: (@Composable RowScope.() -> Unit)? = null,
    start: @Composable RowScope.() -> Unit,
) {
    val row = { content: @Composable RowScope.() -> Unit ->
        @Composable { Row(verticalAlignment = Alignment.CenterVertically, content = content) }
    }
    Layout(
        contents = listOf(
            row(start),
            // in a Box: without an app status (first start, sign-in) and nothing under way the bud draws nothing,
            // and every part has to be there to be measured (the desktop app stopped on it, 16 Dec)
            { Box { StatusBud(refreshing = refreshing, refreshingDescription = refreshingDescription, atEnd = true) } },
            row(end),
            row(secondStart ?: {}),
            row(secondEnd ?: {}),
            row(secondEndShort ?: {}),
        ),
        modifier = modifier,
    ) { parts, constraints ->
        val startPart = parts[0]
        val budPart = parts[1]
        val endPart = parts[2]
        val secondStartPart = parts[3]
        val startGap = startInset.roundToPx()
        val endGap = endInset.roundToPx()
        val bud = budPart.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        // a row given no width of its own (it should always have one) is as wide as what is at its end
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else startGap + endGap + bud.width
        val budX = width - endGap - bud.width
        val gap = if (bud.width > 0) BUD_GAP.roundToPx() else 0
        val side = { part: Measurable, room: Int ->
            part.measure(Constraints(maxWidth = room.coerceAtLeast(0), maxHeight = constraints.maxHeight))
        }
        // what is at the end has up to half the row, the bud included
        val endPlaced = side(endPart.first(), (width - startGap - endGap) / 2 - bud.width - gap)
        val endX = budX - (if (endPlaced.width > 0) gap + endPlaced.width else 0)
        val startPlaced = side(startPart.first(), endX - START_GAP.roundToPx() - startGap)
        val firstHeight = maxOf(bud.height, endPlaced.height, startPlaced.height)
        // the second row: its end under the first row's end and the bud, as wide as both if its start still fits, but
        // always wide enough for what is in it
        val span = width - endGap - endX
        val secondStartWidth = secondStartPart.first().maxIntrinsicWidth(constraints.maxHeight)
        val room = width - startGap - endGap
        val besideStart = room - START_GAP.roundToPx() - secondStartWidth
        val fullWidth = parts[4].first().maxIntrinsicWidth(constraints.maxHeight)
        val isShort = secondEndShort != null && secondStart != null && fullWidth > besideStart
        val secondEndPart = if (isShort) parts[5] else parts[4]
        val ownWidth = if (isShort) secondEndPart.first().maxIntrinsicWidth(constraints.maxHeight) else fullWidth
        val secondEndWidth = (if (isShort) ownWidth else maxOf(ownWidth, minOf(span, besideStart)))
            .coerceAtMost(room).coerceAtLeast(0)
        val secondEndPlaced = if (secondEnd == null) null else secondEndPart.first().measure(
            Constraints(minWidth = secondEndWidth, maxWidth = secondEndWidth, maxHeight = constraints.maxHeight),
        )
        val secondStartPlaced = if (secondStart == null) null else side(
            secondStartPart.first(), room - START_GAP.roundToPx() - secondEndWidth,
        )
        val secondHeight = maxOf(secondEndPlaced?.height ?: 0, secondStartPlaced?.height ?: 0)
        val height = (firstHeight + secondHeight).coerceAtLeast(constraints.minHeight)
        layout(width, height) {
            startPlaced.placeRelative(startGap, (firstHeight - startPlaced.height) / 2)
            endPlaced.placeRelative(endX, (firstHeight - endPlaced.height) / 2)
            bud.placeRelative(budX, (firstHeight - bud.height) / 2)
            secondStartPlaced?.placeRelative(startGap, firstHeight + (secondHeight - secondStartPlaced.height) / 2)
            secondEndPlaced?.placeRelative(
                width - endGap - secondEndPlaced.width,
                firstHeight + (secondHeight - secondEndPlaced.height) / 2,
            )
        }
    }
}

/**
 * Room above (and below) a title row, the same on every screen (Home's and Browse's 6 dp), so the bud is at the same
 * height wherever it is.
 */
val TITLE_ROW_PADDING = 6.dp
