// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import snd.komelia.ui.common.components.BREATH_MILLIS
import kotlin.test.Test
import kotlin.test.assertEquals

/** The waiting screen's words by breaths: they change only at the low point of a breath, at about 6, 15 and 36 s. */
class StartupWaitStageTest {
    // the bud starts at the high point of a breath (as the splash left it): the first low point is half a breath in
    private fun stageAt(seconds: Double) =
        WaitStage.after(((seconds * 1000 + BREATH_MILLIS / 2) / BREATH_MILLIS).toInt())

    @Test
    fun `the words follow the wait`() {
        assertEquals(WaitStage.HOLD_ON, stageAt(0.0))
        assertEquals(WaitStage.HOLD_ON, stageAt(5.0))
        assertEquals(WaitStage.ALMOST_THERE, stageAt(7.0))
        assertEquals(WaitStage.ALMOST_THERE, stageAt(14.0))
        assertEquals(WaitStage.TAKING_LONGER, stageAt(15.5))
        assertEquals(WaitStage.TAKING_LONGER, stageAt(35.0))
        assertEquals(WaitStage.CANT_REACH, stageAt(37.0))
        assertEquals(WaitStage.CANT_REACH, stageAt(600.0))
    }

    @Test
    fun `a change of words falls on a breath, never in the middle of one`() {
        val changes = (0..40).zipWithNext().filter { (a, b) -> WaitStage.after(a) != WaitStage.after(b) }
        // each change is between two whole breaths: the low point
        assertEquals(listOf(1 to 2, 3 to 4, 8 to 9), changes)
    }
}
