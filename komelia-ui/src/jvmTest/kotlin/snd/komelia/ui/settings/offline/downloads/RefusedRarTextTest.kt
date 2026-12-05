// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import kotlin.test.Test
import kotlin.test.assertTrue

class RefusedRarTextTest {
    @Test
    fun oneBookIsItSeveralAreThem() {
        assertTrue(refusedRarText(1).startsWith("A CBR (RAR) book wasn't downloaded"))
        assertTrue("Read it streamed" in refusedRarText(1))
        assertTrue(refusedRarText(3).startsWith("3 CBR (RAR) books weren't downloaded"))
        assertTrue("Read them streamed" in refusedRarText(3))
    }
}
