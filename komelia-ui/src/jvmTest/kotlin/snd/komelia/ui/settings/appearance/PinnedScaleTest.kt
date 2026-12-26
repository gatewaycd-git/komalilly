// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whether the preview in Appearance stays in view: it stopped doing so on phones again and again. Heights in dp. */
class PinnedScaleTest {
    /** The visible page on upright phones (the window less its bars), the shortest first. */
    private val phones =
        mapOf("360 x 640" to 456, "411 x 731 (16:9)" to 547, "360 x 780" to 580, "411 x 914" to 700)

    /** The preview is about 530 high on a phone; more with larger text, or once something is added to it. */
    @Test
    fun `it stays on every upright phone, also when the preview has grown a good deal`() {
        for ((phone, viewport) in phones) for (preview in 480..700 step 10) {
            val scale = assertNotNull(pinnedScale(viewport, preview), "$phone, a preview of $preview")
            val leavesRoom = scale * preview <= viewport * PINNED_SHARE_MOST + 1
            assertTrue(leavesRoom, "$phone, $preview: there is room for the settings")
        }
    }

    @Test
    fun `it stays readable for as long as there is room for that`() {
        assertEquals(.6f, pinnedScale(547, 530))    // Android 8 emulator, 26 Dec: it was gone
        assertTrue(pinnedScale(700, 560)!! >= .6f)
    }

    @Test
    fun `as large as it is where it fits`() = assertEquals(1f, pinnedScale(1000, 600))

    @Test
    fun `a little more preview never makes a jump in size`() {
        for (preview in 300..700) {
            val (here, next) = pinnedScale(547, preview) to pinnedScale(547, preview + 1)
            if (here == null || next == null || here == 1f) continue
            assertTrue(here - next in -.001f.. .01f, "$preview: $here, $next")
        }
    }

    @Test
    fun `on a phone on its side it scrolls away`() = assertNull(pinnedScale(250, 450))

    @Test
    fun `nothing is known yet`() {
        assertNull(pinnedScale(0, 500))
        assertNull(pinnedScale(500, 0))
    }
}
