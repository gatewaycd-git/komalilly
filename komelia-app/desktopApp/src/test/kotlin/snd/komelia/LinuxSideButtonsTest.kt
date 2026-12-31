// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlin.test.Test
import kotlin.test.assertEquals

/** That a window hears them: [MouseButtonsWindowTest]. */
class LinuxSideButtonsTest {
    @Test
    fun `Back and Forward as Linux numbers them become the ones Compose knows, the others stay`() {
        assertEquals(listOf(null, null, null, null, null, 4, 5, null), (1..8).map(LinuxSideButtons::known))
    }
}
