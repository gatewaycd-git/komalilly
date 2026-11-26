// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The request spacing, on the test's virtual clock (so waiting a minute takes no time). */
@OptIn(ExperimentalCoroutinesApi::class)
class RequestGateTest {
    private fun TestScope.gate(minGap: Int, perWindow: Int, windowMinutes: Int, maxWaitSeconds: Int = 600) =
        RequestGate(minGap.seconds, perWindow, windowMinutes.minutes, maxWaitSeconds.seconds, testScheduler.timeSource)

    @Test
    fun `requests are spaced by the minimum gap`() = runTest {
        val g = gate(minGap = 2, perWindow = 100, windowMinutes = 1)
        g.enter(); g.enter(); g.enter()
        assertEquals(4_000, currentTime)
    }

    @Test
    fun `no more than the allowance per window`() = runTest {
        val g = gate(minGap = 0, perWindow = 3, windowMinutes = 1)
        repeat(3) { g.enter() }
        assertEquals(0, currentTime)
        g.enter() // the fourth waits until the first leaves the window
        assertEquals(60_000, currentTime)
    }

    @Test
    fun `a wait longer than allowed is refused at once`() = runTest {
        val g = gate(minGap = 0, perWindow = 1, windowMinutes = 60, maxWaitSeconds = 10)
        g.enter()
        val e = assertFailsWith<SourceProblem.RateLimited> { g.enter() }
        assertEquals(3600L, e.retryAfterSeconds)
        assertEquals(0, currentTime)
    }

    @Test
    fun `a source's own too-many-requests holds every request back`() = runTest {
        val g = gate(minGap = 0, perWindow = 100, windowMinutes = 1)
        g.blockFor(30.seconds)
        g.blockFor(5.seconds) // a shorter block never shortens the longer one
        g.enter()
        assertEquals(30_000, currentTime)
    }

    @Test
    fun `the built-in limits stay under each source's published ones`() = runTest {
        // ComicVine: 200 per hour; we allow 180, at least 1.5 s apart
        val cv = RequestGate.comicVine(testScheduler.timeSource)
        repeat(3) { cv.enter() }
        assertEquals(3_000, currentTime)
    }
}
