// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import snd.komelia.settings.model.TextSize
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass

/**
 * How much bigger (or smaller) the app's text is. Automatic: phones and desktop as designed, tablets a little bigger
 * the wider the screen, so descriptions and lists read comfortably at arm's length.
 */
fun textScale(size: TextSize, platform: PlatformType, width: WindowSizeClass): Float = when (size) {
    TextSize.SMALL -> 0.9f
    TextSize.MEDIUM -> 1f
    TextSize.LARGE -> 1.15f
    TextSize.AUTO -> if (platform != PlatformType.MOBILE) 1f else when (width) {
        WindowSizeClass.COMPACT -> 1f
        WindowSizeClass.MEDIUM -> 1.08f
        WindowSizeClass.EXPANDED, WindowSizeClass.FULL -> 1.12f
    }
}

private fun TextUnit.times(f: Float): TextUnit = if (isSpecified) this * f else this
private fun TextStyle.scaled(f: Float) = copy(fontSize = fontSize.times(f), lineHeight = lineHeight.times(f))

/** Material's type scale with every size (and line height) multiplied by [factor]. */
fun scaledTypography(factor: Float, base: Typography = Typography()): Typography =
    if (factor == 1f) base else base.copy(
        displayLarge = base.displayLarge.scaled(factor), displayMedium = base.displayMedium.scaled(factor),
        displaySmall = base.displaySmall.scaled(factor), headlineLarge = base.headlineLarge.scaled(factor),
        headlineMedium = base.headlineMedium.scaled(factor), headlineSmall = base.headlineSmall.scaled(factor),
        titleLarge = base.titleLarge.scaled(factor), titleMedium = base.titleMedium.scaled(factor),
        titleSmall = base.titleSmall.scaled(factor), bodyLarge = base.bodyLarge.scaled(factor),
        bodyMedium = base.bodyMedium.scaled(factor), bodySmall = base.bodySmall.scaled(factor),
        labelLarge = base.labelLarge.scaled(factor), labelMedium = base.labelMedium.scaled(factor),
        labelSmall = base.labelSmall.scaled(factor),
    )
