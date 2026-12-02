// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.CardSizing
import snd.komelia.ui.theme.LocalPageLayout
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Card size as covers per row (user 2026-11-20). Appearance offers every count that fits the screen as one pill, a few
 * large covers on the left to many small ones on the right (a slider until 2026-11-21), and shows "N per row". A grid
 * fills its width, so a count is also a cover size. When the screen changes (rotation, another device) the setting
 * keeps either the count's place in the range (the default: covers stay about the same size, a wider screen shows
 * more) or, with "Keep the number of covers per row", the count itself, lowered only when it can't fit (covers
 * grow or shrink instead). See [CardSizing].
 */

/** The narrowest a cover gets: still a readable cover and title. */
val MIN_COVER_WIDTH = 90.dp

/** The widest a cover gets in the range offered. */
val MAX_COVER_WIDTH = 420.dp

/** The gap between covers in the grids. */
val COVER_GAP = 15.dp

/** The card setting, provided by MainView for every screen. Null outside it (previews), see [screenCardWidth]. */
val LocalCardSizing = compositionLocalOf<CardSizing?> { null }

/** How wide each cover is when [count] covers fill a grid [gridWidth] wide. */
fun coverWidth(gridWidth: Dp, count: Int): Dp = (gridWidth - COVER_GAP * (count - 1)) / count

/** How many covers at least [width] wide fit a grid [gridWidth] wide (what the grids do with a minimum size). */
fun coversPerRow(gridWidth: Dp, width: Dp): Int =
    ((gridWidth + COVER_GAP) / (width + COVER_GAP)).toInt().coerceAtLeast(1)

/** The counts offered on a grid [gridWidth] wide, fewest first: covers between the narrowest and widest allowed. */
fun coverCounts(gridWidth: Dp): IntRange {
    var fewest = 1
    while (coverWidth(gridWidth, fewest) > MAX_COVER_WIDTH) fewest++
    var most = fewest
    while (coverWidth(gridWidth, most + 1) >= MIN_COVER_WIDTH) most++
    return fewest..most
}

/** The counts from the smallest covers to the largest: the order the saved position runs in. */
fun smallestCoversFirst(gridWidth: Dp): List<Int> = coverCounts(gridWidth).reversed().toList()

/** Where [count] stands in this screen's range, 0 (smallest covers) to 1 (largest): the saved position. */
fun sizePosition(gridWidth: Dp, count: Int): Float {
    val stops = smallestCoversFirst(gridWidth)
    if (stops.size < 2) return 0.5f
    val index = stops.indexOf(count.coerceIn(coverCounts(gridWidth)))
    return index.toFloat() / (stops.size - 1)
}

/** The window width the old saved card width was meant for (a tablet in landscape); see [legacyCoverWidth]. */
val LEGACY_REFERENCE_WINDOW = 1280.dp

/**
 * The cover width an older version gave the saved [width] on a window [windowWidth] wide: exact at
 * [LEGACY_REFERENCE_WINDOW], smaller on narrower windows but less than proportionally (so phones kept the size
 * they showed before the setting counted covers).
 */
fun legacyCoverWidth(width: Dp, windowWidth: Dp): Dp = width * sqrt(windowWidth / LEGACY_REFERENCE_WINDOW)

/** The count the card setting gives on a grid [gridWidth] wide, in a window [windowWidth] wide. */
fun coverCountFor(sizing: CardSizing, gridWidth: Dp, windowWidth: Dp): Int {
    val counts = coverCounts(gridWidth)
    val savedCount = sizing.count
    if (sizing.keepCount && savedCount != null) {
        // the chosen count if it fits, otherwise the most that fit: never more covers than chosen
        return savedCount.coerceAtMost(counts.last).coerceAtLeast(1)
    }
    val position = sizing.position
    if (sizing.keepCount || position == null) {
        // not moved since the card width was a number: what that width gives on this screen
        return coversPerRow(gridWidth, legacyCoverWidth(sizing.legacyWidth.dp, windowWidth)).coerceIn(counts)
    }
    val stops = smallestCoversFirst(gridWidth)
    val index = (position * (stops.size - 1)).roundToInt().coerceIn(stops.indices)
    return stops[index]
}

/** The width Browse's grids get on this window: the window less its page margins. */
@Composable
fun gridWidthOfThisScreen(): Dp = windowWidthOfThisScreen() - LocalPageLayout.current.margin * 2

/** The window's width in dp. */
@Composable
internal fun windowWidthOfThisScreen(): Dp =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/**
 * The minimum cover width a grid on this screen should use, so it shows the number of covers per row the card
 * setting gives here. [saved] is the stored width, used only where no setting is provided (previews).
 */
@Composable
fun screenCardWidth(saved: Dp): Dp {
    val sizing = LocalCardSizing.current ?: return saved
    val gridWidth = gridWidthOfThisScreen()
    val count = coverCountFor(sizing, gridWidth, windowWidthOfThisScreen())
    // a hair under the exact width, so rounding never drops a cover
    return coverWidth(gridWidth, count) - 0.5.dp
}

/**
 * The columns for a grid of covers: [GridCells.Adaptive] with [minSize] where no card setting is provided
 * (previews), else the count the card setting gives for the grid's OWN width. Grids can be narrower than the
 * window less its margins (Browse's A-Z strip), so a width worked out from the window could drop a cover.
 */
@Composable
fun coverGridCells(minSize: Dp): GridCells {
    val sizing = LocalCardSizing.current ?: return GridCells.Adaptive(minSize)
    return CoverCountCells(sizing, windowWidthOfThisScreen())
}

private data class CoverCountCells(val sizing: CardSizing, val windowWidth: Dp) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = coverCountFor(sizing, availableSize.toDp(), windowWidth)
        // equal columns, the pixels left over shared out one each from the left (as GridCells.Fixed does)
        val cellsWidth = availableSize - spacing * (count - 1)
        val cell = cellsWidth / count
        val leftOver = cellsWidth % count
        return List(count) { cell + if (it < leftOver) 1 else 0 }
    }
}
