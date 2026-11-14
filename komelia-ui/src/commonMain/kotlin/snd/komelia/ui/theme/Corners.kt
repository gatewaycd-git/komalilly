// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.CornerStyle

/**
 * The corner style of the interface (cards, chips, dialogs, buttons): the "Corners" pick of Settings > Appearance,
 * or "Interface corners" when the two are set separately.
 */
val LocalCornerStyle = staticCompositionLocalOf { CornerStyle.ROUND }

/** The corner style of covers: "Corners", or "Cover corners" when the two are set separately. */
val LocalCoverCornerStyle = staticCompositionLocalOf { CornerStyle.ROUND }

/** How much each style multiplies a corner radius; [CornerStyle.ROUND] is the app as designed. */
val CornerStyle.factor: Float
    get() = when (this) {
        CornerStyle.SQUARE -> 0f
        CornerStyle.SOFT -> 0.6f
        CornerStyle.ROUND -> 1f
        CornerStyle.EXTRA -> 1.8f
    }

/** A rounded shape whose [radius] follows the Corners setting. Use instead of a fixed RoundedCornerShape. */
@Composable
@ReadOnlyComposable
fun cornerShape(radius: Dp): RoundedCornerShape = RoundedCornerShape(radius * LocalCornerStyle.current.factor)

/** A cover's rounded shape; its [radius] follows the cover corner style. Use for anything that shows a cover. */
@Composable
@ReadOnlyComposable
fun coverShape(radius: Dp): RoundedCornerShape = RoundedCornerShape(radius * LocalCoverCornerStyle.current.factor)

/** Material's own shapes (cards, chips, menus, dialogs, sheets, text fields) for a corner style. */
fun appShapes(style: CornerStyle, base: Shapes = Shapes()): Shapes {
    if (style == CornerStyle.ROUND) return base
    val f = style.factor
    return Shapes(
        extraSmall = RoundedCornerShape(4.dp * f),
        small = RoundedCornerShape(8.dp * f),
        medium = RoundedCornerShape(12.dp * f),
        large = RoundedCornerShape(16.dp * f),
        extraLarge = RoundedCornerShape(28.dp * f),
    )
}

/** Buttons and other pills: fully round unless corners are set to Square or Soft. */
@Composable
fun pillShape(): Shape = when (LocalCornerStyle.current) {
    CornerStyle.SQUARE -> RoundedCornerShape(2.dp)
    CornerStyle.SOFT -> RoundedCornerShape(10.dp)
    CornerStyle.ROUND, CornerStyle.EXTRA -> ButtonDefaults.shape
}
