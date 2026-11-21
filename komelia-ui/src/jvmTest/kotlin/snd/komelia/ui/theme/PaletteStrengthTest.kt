// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.ui.graphics.Color
import snd.komelia.settings.model.PaletteStrength
import snd.komelia.settings.model.ThemeBackground
import snd.komelia.settings.model.ThemeMode
import snd.komelia.settings.model.ThemeSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Palette strength": how far a palette colours the backgrounds and cards. */
class PaletteStrengthTest {
    private fun theme(palette: String, strength: PaletteStrength, mode: ThemeMode = ThemeMode.LIGHT) =
        ThemeBuilder.build(
            ThemeSettings(palette = palette, mode = mode, paletteStrength = strength),
            systemDark = false
        )

    private fun chroma(color: Color) = Oklch.from(color).c

    @Test
    fun subtleIsTheDefault() {
        assertEquals(PaletteStrength.SUBTLE, ThemeSettings().paletteStrength)
    }

    @Test
    fun eachStepColoursTheCardsMore() {
        for (palette in Palettes.presets.filterNot { it.mono }) for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val (subtle, stronger, strongest) = PaletteStrength.entries.map {
                chroma(theme(palette.id, it, mode).colorScheme.surfaceVariant)
            }
            assertTrue(
                subtle < stronger && stronger < strongest,
                "${palette.name} $mode: $subtle, $stronger, $strongest"
            )
        }
    }

    @Test
    fun strongestLeansTowardThePalettesOwnColour() {
        // Moss is a green accent on warm greys: only Strongest turns the greys green
        val green = Oklch.from(Palettes.presets.first { it.id == "moss" }.accent).h
        val stronger = Oklch.from(theme("moss", PaletteStrength.STRONGER).colorScheme.surfaceVariant).h
        val strongest = Oklch.from(theme("moss", PaletteStrength.STRONGEST).colorScheme.surfaceVariant).h
        assertTrue(kotlin.math.abs(strongest - green) < 8, "strongest hue $strongest vs accent $green")
        assertTrue(kotlin.math.abs(stronger - green) > 30, "stronger keeps the warm lean, was $stronger")
    }

    @Test
    fun blackStaysBlackAndOnlyItsCardsTakeTheColour() {
        for (strength in PaletteStrength.entries) {
            val scheme = theme("plum", strength, ThemeMode.BLACK).colorScheme
            assertEquals(Color.Black, scheme.background, "$strength")
            if (strength == PaletteStrength.SUBTLE) assertTrue(chroma(scheme.surfaceVariant) < 0.001)
            else assertTrue(chroma(scheme.surfaceVariant) > 0.02, "$strength cards should be tinted")
        }
    }

    @Test
    fun monoAndACustomNeutralBackgroundStayGrey() {
        val custom = ThemeSettings(
            palette = ThemeSettings.CUSTOM_PALETTE, customBackground = ThemeBackground.NEUTRAL,
            paletteStrength = PaletteStrength.STRONGEST,
        )
        assertTrue(chroma(ThemeBuilder.build(custom, systemDark = false).colorScheme.surfaceVariant) < 0.004)
        assertTrue(chroma(theme("mono", PaletteStrength.STRONGEST).colorScheme.surfaceVariant) < 0.004)
    }
}
