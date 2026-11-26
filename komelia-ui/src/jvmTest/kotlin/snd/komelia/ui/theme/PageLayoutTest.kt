// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.ui.unit.dp
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The series and book pages' layout per window size. */
class PageLayoutTest {

    @Test
    fun aPhoneInLandscapeGetsASmallCoverAndTheDetailsBelow() {
        val layout = pageLayout(MOBILE, width = EXPANDED, height = COMPACT)
        assertFalse(layout.wide)
        assertEquals(130.dp, layout.cover)
    }

    @Test
    fun aTabletInLandscapeKeepsTheWideLayout() {
        val layout = pageLayout(MOBILE, width = EXPANDED, height = MEDIUM)
        assertTrue(layout.wide)
        assertEquals(230.dp, layout.cover)
    }

    @Test
    fun aTabletInPortraitHasTheDetailsBelow() {
        val layout = pageLayout(MOBILE, width = MEDIUM, height = EXPANDED)
        assertFalse(layout.wide)
        assertEquals(190.dp, layout.cover)
    }

    @Test
    fun aMediumDesktopWindowIsWide() {
        val layout = pageLayout(DESKTOP, width = MEDIUM, height = MEDIUM)
        assertTrue(layout.wide)
        assertEquals(230.dp, layout.cover)
    }

    @Test
    fun onlyAPhoneOnItsSideIsAShortWindow() {
        assertEquals(COMPACT, WindowSizeClass.fromHeightDp(411.dp)) // phone, 1080 px at 420 dpi
        assertEquals(MEDIUM, WindowSizeClass.fromHeightDp(500.dp)) // tablet, 1200 px at 240 dpi
        assertEquals(MEDIUM, WindowSizeClass.fromHeightDp(800.dp)) // Pixel Tablet
    }
}
