// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import snd.komelia.ui.Theme
import snd.komelia.ui.Theme.ThemeType
import kotlin.math.max
import kotlin.math.min

/**
 * The fork's colours beyond Material's roles.
 * [accent2] is the reading colour (badges, progress, Up next); it equals [accent] unless "Second accent" is on.
 * Status colours ([warning], [success]; errors use the scheme's error) don't change with the palette.
 */
@Immutable
data class AppColors(
    val accent: Color,
    val onAccent: Color,
    val accent2: Color,
    val onAccent2: Color,
    val warning: Color,
    val onWarning: Color,
    val success: Color,
    val onSuccess: Color,
    /** Behind the pages in the reader: black unless "Reader follows the theme" is on. */
    val readerBackground: Color,
) {
    companion object {
        fun fromScheme(scheme: ColorScheme, dark: Boolean) = AppColors(
            accent = scheme.secondary,
            onAccent = scheme.onSecondary,
            accent2 = scheme.tertiary,
            onAccent2 = scheme.onTertiary,
            warning = if (dark) Color(0xFFE8B13A) else Color(0xFFB07A00),
            onWarning = Color(0xFF1A1A1A),
            success = if (dark) Color(0xFF5FBF7D) else Color(0xFF2E7D4A),
            onSuccess = if (dark) Color(0xFF0D1A10) else Color.White,
            readerBackground = Color.Black,
        )
    }
}

/**
 * Builds the whole theme from a palette and a mode. Every colour comes from three inputs: the accent, how the
 * greys lean ([Tone]) and the lightness levels of the mode. The accent is lightened (dark modes) or darkened
 * (light mode) until it reads at 4.5:1 against the background, so any custom pick stays legible.
 */
object ThemeBuilder {

    fun build(settings: ThemeSettings, systemDark: Boolean): Theme =
        build(
            Palettes.of(settings), resolveMode(settings.mode, systemDark), settings.secondAccent,
            settings.readerFollowsTheme, settings.paletteStrength,
        )

    fun resolveMode(mode: ThemeMode, systemDark: Boolean): ThemeMode = when (mode) {
        ThemeMode.SYSTEM -> if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT
        else -> mode
    }

    // read top to bottom: levels, surfaces, text, accents, then the light or dark Material scheme (which differ in a
    // few colours, easier to compare side by side than merged)
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun build(
        palette: Palette,
        mode: ThemeMode,
        secondAccent: Boolean,
        readerFollowsTheme: Boolean,
        strength: PaletteStrength = PaletteStrength.SUBTLE,
    ): Theme {
        val dark = mode != ThemeMode.LIGHT
        val black = mode == ThemeMode.BLACK
        val acc = Oklch.from(palette.accent)
        val (toneHue, toneChroma) = tone(palette, acc.h, dark, strength)
        // Black keeps a true black background; its cards stay grey too unless the palette is set stronger
        val c = if (black && strength == PaletteStrength.SUBTLE) 0.0 else toneChroma
        val paperLight = palette.tone == Tone.PAPER && !dark

        val levels = when {
            black -> Levels(bg = 0.0, surf = 0.15, surf2 = 0.21, line = 0.27, bright = 0.40)
            dark -> Levels(bg = 0.175, surf = 0.215, surf2 = 0.26, line = 0.315, bright = 0.45)
            paperLight -> Levels(bg = 0.955, surf = 0.98, surf2 = 0.915, line = 0.86, bright = 0.78)
            else -> Levels(bg = 0.972, surf = 0.993, surf2 = 0.93, line = 0.875, bright = 0.80)
        }
        val bg = Oklch(levels.bg, if (black) 0.0 else c, toneHue).toColor()
        val surf = Oklch(levels.surf, c, toneHue).toColor()
        val surf2 = Oklch(levels.surf2, c * 1.1, toneHue).toColor()
        val line = Oklch(levels.line, c, toneHue).toColor()
        val bright = Oklch(levels.bright, c, toneHue).toColor()
        // Material draws switch tracks, outlined buttons and text fields with outline: it must read clearly;
        // outlineVariant is the faint one for dividers
        val outline = Oklch(if (dark) 0.62 else 0.58, min(toneChroma * 1.5, 0.03), toneHue).toColor()
        val text = Oklch(if (dark) 0.94 else 0.21, min(toneChroma, 0.012), toneHue).toColor()
        val muted = Oklch(if (dark) 0.74 else 0.47, min(toneChroma * 1.2, 0.02), toneHue).toColor()

        // fitted against the card grey (surf2), the harder of the two backgrounds accents are drawn on
        val accent = if (palette.mono) text else fit(acc, surf2, dark)
        // tonal containers (tonal buttons, selected chips, nav pill): clearly tinted, so they don't look disabled
        val soft = if (palette.mono) surf2 else softOf(acc, dark)
        val onSoft = if (palette.mono) text else onSoftOf(acc, dark)

        val acc2 = Oklch.from(palette.secondAccent)
        val accent2 = if (secondAccent) fit(acc2, surf2, dark) else accent
        val soft2 = if (secondAccent) softOf(acc2, dark) else soft
        val onSoft2 = if (secondAccent) onSoftOf(acc2, dark) else onSoft

        // warnings are amber; with an orange accent they lean yellow so the two don't blur together
        val warnHue = if (!palette.mono && acc.h > 40 && acc.h < 85) 95.0 else 80.0
        val warning = Oklch(if (dark) 0.8 else 0.55, 0.15, warnHue).toColor()
        val success = Oklch(if (dark) 0.75 else 0.5, 0.14, 150.0).toColor()

        val onAccent = palette.onAccent ?: onAccentOf(accent)
        val onAccent2 = palette.onAccent ?: onAccentOf(accent2)
        val scheme = if (dark) darkColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = soft, onPrimaryContainer = onSoft,
            inversePrimary = accent,
            secondary = accent, onSecondary = onAccent, secondaryContainer = soft, onSecondaryContainer = onSoft,
            tertiary = accent2, onTertiary = onAccent2, tertiaryContainer = soft2, onTertiaryContainer = onSoft2,
            background = bg, onBackground = text,
            surface = bg, onSurface = text,
            surfaceVariant = surf2, onSurfaceVariant = muted,
            surfaceTint = accent,
            inverseSurface = text, inverseOnSurface = bg,
            error = Color(red = 240, green = 70, blue = 60), onError = Color.White,
            errorContainer = Color(red = 140, green = 29, blue = 24), onErrorContainer = Color.White,
            outline = outline, outlineVariant = line,
            scrim = Color.Black,
            surfaceBright = bright, surfaceDim = surf,
            surfaceContainerLowest = bg, surfaceContainerLow = surf, surfaceContainer = surf,
            surfaceContainerHigh = surf2, surfaceContainerHighest = surf2,
        ) else lightColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = soft, onPrimaryContainer = onSoft,
            inversePrimary = accent,
            secondary = accent, onSecondary = onAccent, secondaryContainer = soft, onSecondaryContainer = onSoft,
            tertiary = accent2, onTertiary = onAccent2, tertiaryContainer = soft2, onTertiaryContainer = onSoft2,
            background = bg, onBackground = text,
            surface = bg, onSurface = text,
            surfaceVariant = surf2, onSurfaceVariant = muted,
            surfaceTint = accent,
            inverseSurface = text, inverseOnSurface = bg,
            error = Color(red = 220, green = 60, blue = 50), onError = Color.White,
            errorContainer = Color(red = 195, green = 65, blue = 60), onErrorContainer = Color.White,
            outline = outline, outlineVariant = line,
            scrim = Color.Black,
            surfaceBright = bright, surfaceDim = surf2,
            surfaceContainerLowest = surf, surfaceContainerLow = surf, surfaceContainer = surf,
            surfaceContainerHigh = surf2, surfaceContainerHighest = surf2,
        )

        val colors = AppColors(
            accent = accent, onAccent = onAccent,
            accent2 = accent2, onAccent2 = onAccent2,
            warning = warning, onWarning = readableOn(warning),
            success = success, onSuccess = readableOn(success),
            readerBackground = if (readerFollowsTheme) bg else Color.Black,
        )
        return Theme(scheme, if (dark) ThemeType.DARK else ThemeType.LIGHT, colors)
    }

    private fun softOf(color: Oklch, dark: Boolean) =
        Oklch(if (dark) 0.38 else 0.87, min(color.c * 0.6, 0.10), color.h).toColor()

    private fun onSoftOf(color: Oklch, dark: Boolean) =
        Oklch(if (dark) 0.95 else 0.24, min(color.c, 0.10), color.h).toColor()

    /** White on accents wherever it reads (3:1, like Material's own buttons), black only on pale accents. */
    private fun onAccentOf(accent: Color): Color =
        if (contrast(accent, Color.White) >= 3.0) Color.White else Color(0xFF111111)

    private data class Levels(val bg: Double, val surf: Double, val surf2: Double, val line: Double, val bright: Double)

    /**
     * Hue and chroma of the background greys. [PaletteStrength.STRONGER] doubles the lean and gives the neutral
     * presets a tint of their accent; [PaletteStrength.STRONGEST] also leans every palette toward its own accent
     * (Paper keeps its cream), so Moss goes greenish and Rose pinkish. Mono stays grey, and a custom palette with a
     * Neutral background stays neutral: that was the user's pick.
     */
    // a table of hand-tuned numbers per palette tone, strength and light/dark; split up it would read worse
    @Suppress("CyclomaticComplexMethod")
    private fun tone(
        palette: Palette,
        accentHue: Double,
        dark: Boolean,
        strength: PaletteStrength
    ): Pair<Double, Double> {
        val (hue, chroma) = when (palette.tone) {
            Tone.WARM -> 65.0 to if (dark) 0.010 else 0.009
            Tone.COOL -> 250.0 to if (dark) 0.014 else 0.010
            Tone.TINTED -> accentHue to if (dark) 0.020 else 0.011
            Tone.PAPER -> 80.0 to if (dark) 0.018 else 0.022
            Tone.NEUTRAL -> accentHue to 0.002
        }
        if (strength == PaletteStrength.SUBTLE || palette.mono) return hue to chroma
        val most = strength == PaletteStrength.STRONGEST
        return when (palette.tone) {
            Tone.NEUTRAL ->
                if (palette.id == ThemeSettings.CUSTOM_PALETTE) hue to chroma
                else accentHue to if (most) (if (dark) 0.030 else 0.020) else (if (dark) 0.018 else 0.012)
            Tone.PAPER -> hue to chroma * if (most) 1.9 else 1.4
            else -> (if (most) accentHue else hue) to chroma * if (most) 3.2 else 2.0
        }
    }

    /**
     * The accent at a lightness that stands out from [background]. Dark modes lighten it until text in it reads at
     * 4.5:1. Light mode keeps it vivid instead: a fill colour at 3:1 (WCAG for controls and bold text), with a little
     * extra chroma, and yellows/oranges leaning toward orange as they darken so they don't turn brown.
     */
    private fun fit(color: Oklch, background: Color, dark: Boolean): Color {
        if (dark) {
            var l = max(color.l, 0.72)
            var result = Oklch(l, color.c, color.h).toColor()
            var steps = 0
            while (contrast(result, background) < 4.5 && steps++ < 40) {
                l += 0.015
                result = Oklch(l, color.c, color.h).toColor()
            }
            return result
        }
        val hue = if (color.h > 45 && color.h < 115) color.h - (color.h - 45) * 0.35 else color.h
        val chroma = max(color.c, min(0.19, color.c * 1.2))
        var l = min(color.l, 0.70)
        var result = Oklch(l, chroma, hue).toColor()
        var steps = 0
        while (contrast(result, background) < 3.0 && steps++ < 50) {
            l -= 0.01
            result = Oklch(l, chroma, hue).toColor()
        }
        return result
    }
}
