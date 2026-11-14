// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.CornerStyle
import snd.komelia.settings.model.HeadingFont
import snd.komelia.settings.model.ThemeSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The "Corners" setting: Round must be the app exactly as it was, the others scale every radius. */
class CornersTest {
    @Test
    fun roundAndBricolageAreTheDefaults() {
        assertEquals(CornerStyle.ROUND, ThemeSettings().corners)
        assertEquals(HeadingFont.BRICOLAGE, ThemeSettings().headingFont)
    }

    @Test
    fun roundKeepsMaterialsOwnShapes() {
        val base = Shapes()
        assertTrue(appShapes(CornerStyle.ROUND, base) === base)
        assertEquals(1f, CornerStyle.ROUND.factor)
    }

    @Test
    fun squareHasNoRoundingAndEachStyleIsRounderThanTheLast() {
        assertEquals(RoundedCornerShape(0.dp), appShapes(CornerStyle.SQUARE).medium)
        val factors = CornerStyle.entries.map { it.factor }
        assertEquals(factors.sorted(), factors)
        assertEquals(factors.distinct(), factors)
        assertEquals(RoundedCornerShape(12.dp * CornerStyle.EXTRA.factor), appShapes(CornerStyle.EXTRA).medium)
    }

    @Test
    fun oneCornersSettingChangesCoversAndInterfaceUnlessTheyAreSeparated() {
        val together = ThemeSettings(corners = CornerStyle.SQUARE, interfaceCorners = CornerStyle.EXTRA)
        assertEquals(false, together.separateInterfaceCorners, "separate corners are off by default")
        assertEquals(CornerStyle.SQUARE, together.coverCornerStyle)
        assertEquals(CornerStyle.SQUARE, together.interfaceCornerStyle, "the interface pick is ignored while off")

        val separate = together.copy(separateInterfaceCorners = true)
        assertEquals(CornerStyle.SQUARE, separate.coverCornerStyle)
        assertEquals(CornerStyle.EXTRA, separate.interfaceCornerStyle)
    }
}
