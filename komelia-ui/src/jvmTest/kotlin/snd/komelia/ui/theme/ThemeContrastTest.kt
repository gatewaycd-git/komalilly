// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.ui.graphics.Color
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.ThemeMode
import kotlin.test.Test
import kotlin.test.fail

/**
 * Every palette (plus awkward custom accents) in every mode and palette strength, with and without a second accent:
 * each foreground the app draws on a background must be readable. Text pairs need 4.5:1, accent fills, outlines and
 * accent-on-background 3:1 (WCAG for UI components and bold text).
 */
class ThemeContrastTest {

    private val awkwardCustoms = listOf(
        Color(0xFFFFF59D) to "pale yellow",
        Color(0xFF202020) to "near black",
        Color(0xFF0000FF) to "pure blue",
        Color(0xFF00FF00) to "pure green",
        Color(0xFFFFFFFF) to "white",
    ).map { (c, name) -> Palette("custom-$name", "Custom ($name)", c, Tone.TINTED, Color(0xFFFF00FF)) }

    @Test
    fun allThemesAreReadable() {
        val problems = mutableListOf<String>()
        for (palette in Palettes.presets + awkwardCustoms) {
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.BLACK)) {
                for (second in listOf(false, true)) for (strength in PaletteStrength.entries) {
                    val theme = ThemeBuilder.build(
                        palette,
                        mode,
                        secondAccent = second,
                        readerFollowsTheme = false,
                        strength
                    )
                    val s = theme.colorScheme
                    val c = theme.colors
                    fun check(name: String, fg: Color, bg: Color, min: Double) {
                        val ratio = contrast(fg, bg)
                        if (ratio < min) problems += "${palette.name} $mode $strength second=$second: $name ${"%.2f"
                            .format(ratio)} < $min"
                    }
                    // body text
                    check("onSurface/surface", s.onSurface, s.surface, 4.5)
                    check("onSurface/surfaceVariant", s.onSurface, s.surfaceVariant, 4.5)
                    check("onSurface/surfaceContainerLow", s.onSurface, s.surfaceContainerLow, 4.5)
                    check("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5)
                    check("onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 3.0)
                    check("onBackground/background", s.onBackground, s.background, 4.5)
                    // tonal containers
                    check("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
                    check("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5)
                    check("onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5)
                    check("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer, 4.5)
                    // accent fills and their text
                    check("onPrimary/primary", s.onPrimary, s.primary, 3.0)
                    check("onSecondary/secondary", s.onSecondary, s.secondary, 3.0)
                    check("onTertiary/tertiary", s.onTertiary, s.tertiary, 3.0)
                    check("onError/error", s.onError, s.error, 3.0)
                    // accents and status colours drawn on the page (links, labels, icons, progress)
                    check("primary/surface", s.primary, s.surface, 3.0)
                    check("tertiary/surface", s.tertiary, s.surface, 3.0)
                    check("primary/surfaceContainerLow", s.primary, s.surfaceContainerLow, 3.0)
                    check("tertiary/surfaceVariant", s.tertiary, s.surfaceVariant, 3.0)
                    check("error/surface", s.error, s.surface, 3.0)
                    check("warning/surface", c.warning, s.surface, 3.0)
                    check("onWarning/warning", c.onWarning, c.warning, 4.5)
                    check("onSuccess/success", c.onSuccess, c.success, 3.0)
                    // controls: switch tracks, outlined buttons, text fields
                    check("outline/surface", s.outline, s.surface, 3.0)
                }
            }
        }
        if (problems.isNotEmpty()) fail("${problems.size} unreadable pairs:\n" + problems.joinToString("\n"))
    }
}
