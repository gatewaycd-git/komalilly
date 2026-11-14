// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Which colour "Second accent" uses: the palette's own unless another swatch was picked. */
class SecondAccentChoiceTest {
    private fun preset(id: String) = Palettes.presets.first { it.id == id }

    @Test
    fun paletteUsesItsOwnSecondAccentUntilAnotherIsPicked() {
        val settings = ThemeSettings(palette = "lagoon", secondAccent = true)
        assertEquals(preset("lagoon").secondAccent, Palettes.of(settings).secondAccent)
    }

    @Test
    fun pickingAnotherPaletteSwatchUsesThatPalettesAccent() {
        val settings = ThemeSettings(palette = "lagoon", secondAccent = true, secondAccentChoice = "plum")
        assertEquals(preset("plum").accent, Palettes.of(settings).secondAccent)
        assertEquals(preset("lagoon").accent, Palettes.of(settings).accent, "the palette itself must not change")
    }

    @Test
    fun yourOwnColourWorksOnAPresetPalette() {
        val settings = ThemeSettings(
            palette = "lagoon", secondAccent = true,
            secondAccentChoice = ThemeSettings.CUSTOM_PALETTE, customSecondAccent = 0xFF112233,
        )
        assertEquals(0xFF112233, Palettes.of(settings).secondAccent.toArgbLong())
        assertEquals("lagoon", Palettes.of(settings).id)
    }

    @Test
    fun customPalettesOwnSecondAccentIsTheCustomColour() {
        val settings = ThemeSettings(palette = ThemeSettings.CUSTOM_PALETTE, customSecondAccent = 0xFF112233)
        assertEquals(0xFF112233, Palettes.of(settings).secondAccent.toArgbLong())
    }

    @Test
    fun aChoiceThatNoLongerExistsFallsBackToThePalettesOwn() {
        val settings = ThemeSettings(palette = "lagoon", secondAccentChoice = "retired-palette")
        assertEquals(preset("lagoon").secondAccent, Palettes.of(settings).secondAccent)
    }

    @Test
    fun theChoiceOnlyShowsWhileSecondAccentIsOn() {
        val picked = ThemeSettings(palette = "lagoon", secondAccentChoice = "plum")
        val off = ThemeBuilder.build(picked, systemDark = false)
        assertEquals(off.colors.accent, off.colors.accent2, "off: reading elements use the accent")

        val on = ThemeBuilder.build(picked.copy(secondAccent = true, mode = ThemeMode.DARK), systemDark = false)
        assertNotEquals(on.colors.accent, on.colors.accent2)
    }
}
