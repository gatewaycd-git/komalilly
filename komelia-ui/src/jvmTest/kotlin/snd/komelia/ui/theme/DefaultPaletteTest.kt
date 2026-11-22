// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import snd.komelia.settings.model.ThemeSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultPaletteTest {

    @Test
    fun aNewInstallStartsOnTheKomalillyPalette() {
        assertEquals("Komalilly", Palettes.base(ThemeSettings()).name)
        assertEquals("komalilly", Palettes.presets.first().id)
    }

    @Test
    fun aStoredPaletteIsKept() {
        // an install from before Komalilly became the default has "amber" (Marigold) stored and keeps it
        assertEquals("Marigold", Palettes.base(ThemeSettings(palette = "amber")).name)
    }
}
