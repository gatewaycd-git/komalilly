// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material3.InputChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Buttons or chips that stay in one row, each in its place, in every language and at every text size (the user,
 * 25 Dec: a longer word must not move a button to a row of its own). Where the texts don't fit, those with a
 * [SteadyItem.short] form take it, the last one first; then the longest are cut, so their texts need [ChipText].
 * Each item draws one thing.
 *
 * With less room than [splitBelow] there are at most [perNarrowRow] on a row, spread evenly: how many there are
 * decides, never their words.
 */
@Composable
fun SteadyRow(
    items: List<SteadyItem>,
    gap: Dp,
    modifier: Modifier = Modifier,
    rowGap: Dp = gap,
    splitBelow: Dp = 0.dp,
    perNarrowRow: Int = 3,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    Layout(contents = items.map { it.full } + items.map { it.short ?: {} }, modifier = modifier) { parts, constraints ->
        val isSplit = items.size > perNarrowRow && constraints.maxWidth < splitBelow.roundToPx()
        val perRow = if (isSplit) minOf(perNarrowRow, (items.size + 1) / 2) else items.size.coerceAtLeast(1)
        val space = gap.roundToPx()
        val rows = items.indices.chunked(perRow).map { row ->
            val full = row.map { parts[it].first() }
            val short = row.map { parts[items.size + it].firstOrNull() }
            measureRow(full, short, space, constraints)
        }
        val widths = rows.map { row -> row.sumOf { it.width } + space * (row.size - 1) }
        val width = (widths.maxOrNull() ?: 0).coerceAtLeast(constraints.minWidth)
        val height = rows.sumOf(::heightOf) + rowGap.roundToPx() * (rows.size - 1).coerceAtLeast(0)
        layout(width, height.coerceAtLeast(constraints.minHeight)) {
            var y = 0
            rows.forEachIndexed { index, row ->
                // from the start on, whichever side that is: placeRelative turns it around
                var x = alignment.align(widths[index], width, LayoutDirection.Ltr)
                row.forEach {
                    it.placeRelative(x, y + (heightOf(row) - it.height) / 2)
                    x += it.width + space
                }
                y += heightOf(row) + rowGap.roundToPx()
            }
        }
    }
}

/** The [SteadyRow] of a card in Settings: on a phone, and beside the list of settings, it is narrower than this. */
val CARD_ROW = 480.dp

private fun heightOf(row: List<Placeable>) = row.maxOfOrNull { it.height } ?: 0

private fun measureRow(
    full: List<Measurable>,
    short: List<Measurable?>,
    space: Int,
    constraints: Constraints,
): List<Placeable> {
    val shown = full.toMutableList()
    val widths = full.map { it.maxIntrinsicWidth(constraints.maxHeight) }.toMutableList()
    val room = if (constraints.hasBoundedWidth) constraints.maxWidth - space * (full.size - 1) else widths.sum()
    for (index in full.indices.reversed()) {
        if (widths.sum() <= room) break
        val icon = short[index] ?: continue
        shown[index] = icon
        widths[index] = icon.maxIntrinsicWidth(constraints.maxHeight)
    }
    val longest = longestThatFits(widths, room)
    return shown.map { it.measure(Constraints(maxWidth = longest, maxHeight = constraints.maxHeight)) }
}

/**
 * One of a few choices as chips. [perNarrowRow]: how many a phone shows side by side, fewer where the words are long;
 * the same in every language.
 */
@Composable
fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    perNarrowRow: Int = 3,
) = SteadyRow(
    items = options.map { option ->
        SteadyItem {
            InputChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { ChipText(label(option)) },
            )
        }
    },
    gap = 10.dp,
    rowGap = 0.dp,
    splitBelow = CARD_ROW,
    perNarrowRow = perNarrowRow,
)

/** The text of a button or chip: always one line, cut where there is no room, so the control keeps its height. */
@Composable
fun ChipText(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) =
    Text(text, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = modifier)

/** How wide the widest may be for all of [widths] to fit into [room]: only the longest ones give way. */
internal fun longestThatFits(widths: List<Int>, room: Int): Int {
    var left = room
    widths.sorted().forEachIndexed { index, width ->
        val share = left / (widths.size - index)
        if (width > share) return share.coerceAtLeast(0)
        left -= width
    }
    return widths.maxOrNull() ?: 0
}
