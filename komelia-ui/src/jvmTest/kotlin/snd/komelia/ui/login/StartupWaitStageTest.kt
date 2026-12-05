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

    @Test
    fun `the words are unseen whenever they change, and fade in and out with the bud`() {
        val low = 0f
        val breathingIn = 0.25f
        val breathingOut = 0.75f
        // not before the bud's first low point
        assertEquals(0f, wordsAlpha(breaths = 0, phase = breathingIn, level = 0.5f))
        // new words fade in from nothing, with the bud
        assertEquals(0.5f, wordsAlpha(breaths = 1, phase = breathingIn, level = 0.5f))
        assertEquals(0f, wordsAlpha(breaths = 1, phase = low, level = 0f))
        // the breath before a change: out to nothing at the low point, where they change
        assertEquals(0.5f, wordsAlpha(breaths = 1, phase = breathingOut, level = 0.5f))
        assertEquals(0f, wordsAlpha(breaths = 2, phase = low, level = 0f))
        // a breath with no change at either end (6: "Taking longer than usual" from 4 to 8): they don't go out
        assertEquals(0.25f, wordsAlpha(breaths = 6, phase = breathingOut, level = 0f))
        assertEquals(0.25f, wordsAlpha(breaths = 6, phase = breathingIn, level = 0f))
        // each change, and the last before the can't-reach page, falls on nothing
        (1..12).forEach { breaths ->
            if (WaitStage.after(breaths) != WaitStage.after(breaths - 1)) {
                assertEquals(0f, wordsAlpha(breaths, phase = low, level = 0f), "at breath ${'$'}breaths")
                assertEquals(0f, wordsAlpha(breaths - 1, phase = 0.9999f, level = 0f), "before breath ${'$'}breaths")
            }
        }
    }
}
