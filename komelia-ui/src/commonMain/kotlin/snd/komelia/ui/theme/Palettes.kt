// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.ui.graphics.Color
import snd.komelia.settings.model.OnAccentText
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.ThemeSettings

/** How a palette's greys lean. [PAPER] is Paper's own cream/sepia, not offered for custom palettes. */
enum class Tone { NEUTRAL, WARM, COOL, TINTED, PAPER }

/**
 * A palette: an accent, how the background greys lean, and the colour used for reading badges and progress
 * when "Second accent" is on. [mono] palettes use the text colour as their accent (no colour at all).
 */
data class Palette(
    val id: String,
    val name: String,
    val accent: Color,
    val tone: Tone,
    val secondAccent: Color,
    val mono: Boolean = false,
    /** Fixed text colour on accents (custom palettes); null picks whichever reads. */
    val onAccent: Color? = null,
)

object Palettes {
    val presets = listOf(
        // fork: the app's own colour, the default for new installs: the soft green of a lily bud before it opens,
        // with the blush of its tip as the second accent
        Palette("komalilly", "Komalilly", Color(0xFF79A68A), Tone.TINTED, Color(0xFFE29AAB)),
        Palette("amber", "Marigold", Color(0xFFE39B2E), Tone.NEUTRAL, Color(0xFF5B8DEF)),
        Palette("classic", "Bluebell", Color(0xFF5783D4), Tone.NEUTRAL, Color(0xFFF2A531)),
        Palette("ember", "Ember", Color(0xFFE4572E), Tone.WARM, Color(0xFFF2B33D)),
        Palette("rose", "Rose", Color(0xFFE5577E), Tone.WARM, Color(0xFF7FB3D5)),
        Palette("plum", "Plum", Color(0xFFA66CD9), Tone.TINTED, Color(0xFFE6A23C)),
        Palette("indigo", "Indigo Night", Color(0xFF7381FF), Tone.TINTED, Color(0xFFFFB454)),
        Palette("lagoon", "Lagoon", Color(0xFF22A6A0), Tone.COOL, Color(0xFFF08A5D)),
        Palette("moss", "Moss", Color(0xFF7FA650), Tone.WARM, Color(0xFFD9A441)),
        Palette("sakura", "Sakura", Color(0xFFEE8FB4), Tone.TINTED, Color(0xFF8FB8EE)),
        Palette("paper", "Paper", Color(0xFFA8703A), Tone.PAPER, Color(0xFF4F7CA8)),
        Palette("slate", "Storm", Color(0xFF6F95B8), Tone.COOL, Color(0xFFD49A5A)),
        Palette("mono", "Mono", Color(0xFF9AA0A6), Tone.NEUTRAL, Color(0xFFE39B2E), mono = true),
    )

    /** Suggested accents on the Custom colours page. */
    val suggestedAccents = listOf(
        Color(0xFFE4572E), Color(0xFFE39B2E), Color(0xFFD4B030), Color(0xFF7FA650), Color(0xFF22A6A0),
        Color(0xFF3FA7D6), Color(0xFF5783D4), Color(0xFF7381FF), Color(0xFFA66CD9), Color(0xFFE5577E),
    )

    fun custom(settings: ThemeSettings) = Palette(
        id = ThemeSettings.CUSTOM_PALETTE,
        name = "Custom",
        accent = settings.customAccent.toArgbColor(),
        tone = when (settings.customBackground) {
            ThemeBackground.NEUTRAL -> Tone.NEUTRAL
            ThemeBackground.WARM -> Tone.WARM
            ThemeBackground.COOL -> Tone.COOL
            ThemeBackground.TINTED -> Tone.TINTED
        },
        secondAccent = settings.customSecondAccent.toArgbColor(),
        onAccent = when (settings.customTextOnAccent) {
            OnAccentText.AUTO -> null
            OnAccentText.WHITE -> Color.White
            OnAccentText.BLACK -> Color(0xFF111111)
        },
    )

    /** The preset or custom palette [settings] point at, with its own second accent; an unknown id is the default. */
    fun base(settings: ThemeSettings): Palette =
        if (settings.palette == ThemeSettings.CUSTOM_PALETTE) custom(settings)
        else presets.firstOrNull { it.id == settings.palette } ?: presets.first()

    /** [base] with the second accent the user picked for it (the palette's own unless another was chosen). */
    fun of(settings: ThemeSettings): Palette {
        val base = base(settings)
        val second = when (val choice = settings.secondAccentChoice) {
            ThemeSettings.OWN_SECOND_ACCENT -> base.secondAccent
            ThemeSettings.CUSTOM_PALETTE -> settings.customSecondAccent.toArgbColor()
            else -> presets.firstOrNull { it.id == choice }?.accent ?: base.secondAccent
        }
        return if (second == base.secondAccent) base else base.copy(secondAccent = second)
    }

    /** Settings that turn [palette] into the starting point of a custom palette. */
    fun ThemeSettings.asCustomFrom(palette: Palette): ThemeSettings =
        if (this.palette == ThemeSettings.CUSTOM_PALETTE) this
        else copy(
            palette = ThemeSettings.CUSTOM_PALETTE,
            customAccent = palette.accent.toArgbLong(),
            customBackground = when (palette.tone) {
                Tone.NEUTRAL -> ThemeBackground.NEUTRAL
                Tone.WARM, Tone.PAPER -> ThemeBackground.WARM
                Tone.COOL -> ThemeBackground.COOL
                Tone.TINTED -> ThemeBackground.TINTED
            },
            customSecondAccent = palette.secondAccent.toArgbLong(),
        )
}
