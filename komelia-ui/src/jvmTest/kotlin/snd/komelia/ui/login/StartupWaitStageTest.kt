// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import snd.komelia.ui.common.components.BREATH_MILLIS
import kotlin.test.Test
import kotlin.test.assertEquals

/** The waiting screen's words by breaths: they change only at the low point of a breath, at about 5, 15 and 35 s. */
class StartupWaitStageTest {
    private fun stageAt(seconds: Double) = WaitStage.after((seconds * 1000 / BREATH_MILLIS).toInt())

    @Test
    fun `the words follow the wait`() {
        assertEquals(WaitStage.HOLD_ON, stageAt(0.0))
        assertEquals(WaitStage.HOLD_ON, stageAt(5.0))
        assertEquals(WaitStage.ALMOST_THERE, stageAt(6.0))
        assertEquals(WaitStage.ALMOST_THERE, stageAt(16.0))
        assertEquals(WaitStage.TAKING_LONGER, stageAt(17.0))
        assertEquals(WaitStage.TAKING_LONGER, stageAt(36.0))
        assertEquals(WaitStage.CANT_REACH, stageAt(37.0))
        assertEquals(WaitStage.CANT_REACH, stageAt(600.0))
    }

    @Test
    fun `a change of words falls on a breath, never in the middle of one`() {
        val changes = (0..40).zipWithNext().filter { (a, b) -> WaitStage.after(a) != WaitStage.after(b) }
        // each change is between two whole breaths: the low point
        assertEquals(listOf(1 to 2, 5 to 6, 12 to 13), changes)
    }
}
