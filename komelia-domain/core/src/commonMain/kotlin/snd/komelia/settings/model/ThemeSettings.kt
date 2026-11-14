// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings.model

import kotlinx.serialization.Serializable

/** Light, dark, true black, or whatever the device uses. */
enum class ThemeMode { LIGHT, DARK, BLACK, SYSTEM }

/** Text and icons on accent-coloured buttons and badges in a custom palette. */
enum class OnAccentText { AUTO, WHITE, BLACK }

/** How the greys of a palette lean: plain, warm (amber), cool (blue), or toward the accent. */
enum class ThemeBackground { NEUTRAL, WARM, COOL, TINTED }

/**
 * How far a palette colours the backgrounds and cards: barely ([SUBTLE]), clearly ([STRONGER]), or clearly and
 * always toward the palette's own colour ([STRONGEST]).
 */
enum class PaletteStrength { SUBTLE, STRONGER, STRONGEST }

/**
 * The app's colours: a [mode], a palette (one of the built-in presets by id, or [CUSTOM_PALETTE]),
 * the user's own colours for the custom palette, and two switches.
 * Colours are stored as 0xAARRGGBB.
 */
@Serializable
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.LIGHT,
    val palette: String = DEFAULT_PALETTE,
    val customAccent: Long = 0xFF3FA7D6,
    val customBackground: ThemeBackground = ThemeBackground.NEUTRAL,
    val customSecondAccent: Long = 0xFFE39B2E,
    /** Custom palettes only: text on accents; Automatic picks whichever reads. */
    val customTextOnAccent: OnAccentText = OnAccentText.AUTO,
    /** Reading badges and progress get their own colour instead of the accent. */
    val secondAccent: Boolean = false,
    /**
     * Which colour the second accent is: [OWN_SECOND_ACCENT] for the palette's own, a preset palette's id for that
     * palette's accent, or [CUSTOM_PALETTE] for [customSecondAccent].
     */
    val secondAccentChoice: String = OWN_SECOND_ACCENT,
    /** How far the palette colours backgrounds and cards. */
    val paletteStrength: PaletteStrength = PaletteStrength.SUBTLE,
    /** The reader's page background follows the theme too, not only its controls. */
    val readerFollowsTheme: Boolean = false,
) {
    companion object {
        const val DEFAULT_PALETTE = "amber"
        const val CUSTOM_PALETTE = "custom"
        const val OWN_SECOND_ACCENT = ""
    }
}
