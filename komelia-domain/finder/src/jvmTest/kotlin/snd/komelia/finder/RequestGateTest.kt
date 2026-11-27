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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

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
    fun `usage says how many are used, and when the next is free once none is left`() = runTest {
        val g = gate(minGap = 0, perWindow = 3, windowMinutes = 60)
        repeat(2) { g.enter() }
        assertEquals(GateUsage(used = 2, limit = 3, nextFreeIn = null), g.usage())
        g.enter()
        assertEquals(60.minutes, g.usage().nextFreeIn)
    }

    /** A clock the test moves by hand, for the stored times (wall-clock instants). */
    private class HandClock(var now: Instant) : Clock {
        override fun now() = now
    }

    private class MemoryHistory : GateHistory {
        var times = emptyList<Instant>()
        override suspend fun load() = times
        override suspend fun save(sent: List<Instant>) { times = sent }
    }

    @Test
    fun `the hour's count survives a restart, and forgets requests older than the hour`() = runTest {
        val clock = HandClock(Instant.parse("2026-11-27T10:00:00Z"))
        val history = MemoryHistory()
        fun app() = RequestGate(0.seconds, 180, 60.minutes, 10.seconds, testScheduler.timeSource, history, clock)
        val first = app()
        repeat(5) { first.enter() }
        assertEquals(5, history.times.size)

        clock.now += 20.minutes // the app is restarted 20 minutes later
        assertEquals(5, app().usage().used)

        clock.now += 41.minutes // over an hour since those five
        assertEquals(0, app().usage().used)
    }

    @Test
    fun `a store that can't be read or written only loses the count`() = runTest {
        val broken = object : GateHistory {
            override suspend fun load(): List<Instant> = error("unreadable")
            override suspend fun save(sent: List<Instant>) = error("full")
        }
        val g = RequestGate(0.seconds, 3, 60.minutes, 10.seconds, testScheduler.timeSource, broken)
        g.enter()
        assertEquals(1, g.usage().used)
    }

    @Test
    fun `the built-in limits stay under each source's published ones`() = runTest {
        // ComicVine: 200 per hour; we allow 180, at least 1.5 s apart
        val cv = RequestGate.comicVine(testScheduler.timeSource)
        repeat(3) { cv.enter() }
        assertEquals(3_000, currentTime)
    }
}
