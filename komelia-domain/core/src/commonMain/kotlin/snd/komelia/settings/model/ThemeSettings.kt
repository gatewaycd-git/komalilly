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

/** The typeface of headings; [SYSTEM] is the device's own (Roboto on Android). The others are bundled. */
enum class HeadingFont { BRICOLAGE, SYSTEM, LITERATA, FRAUNCES }

/** How round corners are across the app: covers, cards, chips, dialogs and buttons. [ROUND] is the original look. */
enum class CornerStyle { SQUARE, SOFT, ROUND, EXTRA }

/**
 * Where the cover badges sit: [SPLIT] = on-device badges top left, reading badges (unread count, read button) top
 * right (the original layout); [LEFT] / [RIGHT] = all of them stacked in that corner.
 */
enum class BadgePosition { SPLIT, LEFT, RIGHT }

/** How the cover badges look: [SOLID], [SEE_THROUGH] (the cover shows through) or [OFF] (no badges). */
enum class BadgeLook { SOLID, SEE_THROUGH, OFF }

/**
 * The app's colours: a [mode], a palette (one of the built-in presets by id, or [CUSTOM_PALETTE]),
 * the user's own colours for the custom palette, and two switches; plus the style picks that are not colours
 * ([headingFont], [corners], the badges), which "Reset colours to default" leaves alone.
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
    val headingFont: HeadingFont = HeadingFont.BRICOLAGE,
    /** How round corners are: everything, or only covers when [separateInterfaceCorners] is on. */
    val corners: CornerStyle = CornerStyle.ROUND,
    /** Experimental: the interface (cards, chips, dialogs, buttons) gets its own corner style, [interfaceCorners]. */
    val separateInterfaceCorners: Boolean = false,
    val interfaceCorners: CornerStyle = CornerStyle.ROUND,
    /** The reader's page background follows the theme too, not only its controls. */
    val readerFollowsTheme: Boolean = false,
    val badgePosition: BadgePosition = BadgePosition.SPLIT,
    val badgeLook: BadgeLook = BadgeLook.SOLID,
) {
    /** The corner style of covers. */
    val coverCornerStyle: CornerStyle get() = corners

    /** The corner style of everything that is not a cover. */
    val interfaceCornerStyle: CornerStyle get() = if (separateInterfaceCorners) interfaceCorners else corners

    companion object {
        const val DEFAULT_PALETTE = "amber"
        const val CUSTOM_PALETTE = "custom"
        const val OWN_SECOND_ACCENT = ""
    }
}
