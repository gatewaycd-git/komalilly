// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_absurd
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_extra_extra_large
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_extra_large
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_large
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_medium
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.appearance_card_size_small
import org.jetbrains.compose.resources.StringResource
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The card sizes offered in Appearance (user 2026-11-20: names instead of numbers). [width] is the cover width on
 * the reference screen, a window [REFERENCE_WINDOW_WIDTH] wide (a tablet in landscape); other windows scale it, see
 * [scaledCardWidth]. The setting itself still stores the width.
 */
enum class CardSize(val width: Int, val label: StringResource) {
    SMALL(150, Res.string.appearance_card_size_small),
    MEDIUM(170, Res.string.appearance_card_size_medium),
    LARGE(200, Res.string.appearance_card_size_large),
    EXTRA_LARGE(240, Res.string.appearance_card_size_extra_large),
    EXTRA_EXTRA_LARGE(300, Res.string.appearance_card_size_extra_extra_large),
    ABSURD(350, Res.string.appearance_card_size_absurd);

    companion object {
        /** The size closest to a saved width (older versions saved any width from 150 to 350). */
        fun nearest(width: Int): CardSize {
            var closest = entries.first()
            // sizes go from small to large, so halfway between two sizes ends on the larger one
            for (size in entries) {
                if (abs(size.width - width) <= abs(closest.width - width)) closest = size
            }
            return closest
        }
    }
}

/** The window width at which the sizes are exactly their [CardSize.width]: a tablet in landscape. */
val REFERENCE_WINDOW_WIDTH = 1280.dp

/**
 * How wide covers are on this window for the [saved] card width: the saved width snapped to its [CardSize], then
 * scaled with the window. The scale is the square root of the window's width against the reference, so covers
 * shrink on small screens and grow on large ones, but far less than the screen does: on a phone a size shows a few
 * readable covers per row instead of many tiny ones.
 */
@Composable
fun scaledCardWidth(saved: Dp): Dp {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return scaledCardWidth(saved, windowWidth)
}

/** [scaledCardWidth] for a given window width (tests, previews). */
fun scaledCardWidth(saved: Dp, windowWidth: Dp): Dp {
    val size = CardSize.nearest(saved.value.toInt())
    if (windowWidth <= 0.dp) return size.width.dp
    val scale = sqrt(windowWidth / REFERENCE_WINDOW_WIDTH)
    return size.width.dp * scale
}
