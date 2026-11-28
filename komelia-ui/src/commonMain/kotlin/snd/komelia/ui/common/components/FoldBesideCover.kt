// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle

/**
 * On wide screens the description sits beside the cover: folded where the cover ends (with "More…"), so the page
 * doesn't run on beside empty space below the cover until asked.
 */
@Stable
class FoldBesideCover {
    internal var coverBottom by mutableFloatStateOf(0f)
    internal var textTop by mutableFloatStateOf(0f)
}

@Composable
fun rememberFoldBesideCover() = remember { FoldBesideCover() }

/** On the cover: where it ends. */
fun Modifier.foldCover(fold: FoldBesideCover): Modifier =
    this.onGloballyPositioned { fold.coverBottom = it.positionInRoot().y + it.size.height }

/** On the description: where it starts. */
fun Modifier.foldText(fold: FoldBesideCover): Modifier =
    this.onGloballyPositioned { fold.textTop = it.positionInRoot().y }

/** How many lines of [style] fit between the description's start and the cover's end; at least [MIN_FOLDED_LINES]. */
@Composable
fun FoldBesideCover.lines(style: TextStyle): Int {
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toPx() }
    if (lineHeight <= 0f || coverBottom <= textTop) return MIN_FOLDED_LINES
    return ((coverBottom - textTop) / lineHeight).toInt().coerceAtLeast(MIN_FOLDED_LINES)
}

const val MIN_FOLDED_LINES = 3

/** Lines of the description a phone shows folded. */
const val PHONE_FOLDED_LINES = 4
