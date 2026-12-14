// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import kotlin.test.Test
import kotlin.test.assertEquals

class RecoveryTest {
    private val now = 1_000_000_000L

    @Test
    fun theFirstTimeItGoesBackToThePageThatWasOpen() {
        assertEquals(Recovery.WHERE_IT_WAS, Recovery.after(emptyList(), now))
    }

    @Test
    fun failingAgainShortlyAfterItOpensOnHomeAndThenStops() {
        assertEquals(Recovery.AT_HOME, Recovery.after(listOf(now - 5_000), now))
        assertEquals(Recovery.STOP, Recovery.after(listOf(now - 60_000, now - 5_000), now))
    }

    @Test
    fun whatFailedLongAgoDoesNotCount() {
        assertEquals(Recovery.WHERE_IT_WAS, Recovery.after(listOf(now - 3_600_000, now - 300_000), now))
    }

    @Test
    fun aClockSetBackDoesNotKeepItFromStartingAgain() {
        assertEquals(Recovery.WHERE_IT_WAS, Recovery.after(listOf(now + 86_400_000, now + 86_500_000), now))
    }
}
