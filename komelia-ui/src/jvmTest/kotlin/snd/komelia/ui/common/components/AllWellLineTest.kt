// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_tickles
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AllWellLineTest {
    @Test
    fun itTicklesAboutOneTimeInFifty() {
        val random = Random(1)
        val lines = List(50_000) { allWellLine(random) }
        val tickles = lines.count { it == Res.string.status_all_well_tickles }
        assertTrue(tickles in 850..1150, "tickled $tickles times in 50,000")
        assertEquals(8, lines.toSet().size, "the other lines still come up")
    }
}
