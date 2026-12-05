// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HeartbeatTrackerTest {
    private val timeout = 30_000L

    private fun HeartbeatTracker.online(reachable: Boolean, now: Long) =
        onPingResult(reachable, now, isOffline = false, timeoutMs = timeout)

    private fun HeartbeatTracker.offline(reachable: Boolean, now: Long) =
        onPingResult(reachable, now, isOffline = true, timeoutMs = timeout)

    @Test
    fun onlineFailuresBelowTimeoutAreNotReported() {
        val tracker = HeartbeatTracker()
        assertFalse(tracker.online(false, 10_000).serverUnreachable)
        assertFalse(tracker.online(false, 39_999).serverUnreachable)
    }

    @Test
    fun onlineFailuresPastTimeoutAreReported() {
        val tracker = HeartbeatTracker()
        tracker.online(false, 10_000)
        assertTrue(tracker.online(false, 40_000).serverUnreachable)
    }

    /** One ping that waited for its whole time limit: retrying, not down, however long ago the last answer was. */
    @Test
    fun oneSlowPingIsNotDown() {
        val tracker = HeartbeatTracker()
        val slow = tracker.online(false, 31_000)
        assertFalse(slow.serverDown)
        assertTrue(slow.reconnecting)
        assertFalse(tracker.online(true, 38_000).serverDown)
        assertTrue(tracker.online(false, 70_000).reconnecting, "a later miss starts counting again")
    }

    /**
     * The time counts from the first missed ping, not from the last answer: a 6 s network cut that began just before
     * a ping was due switched to the downloads with a 15 s setting (seen on the phone emulator).
     */
    @Test
    fun aShortCutLongAfterTheLastAnswerIsNotDown() {
        val tracker = HeartbeatTracker()
        tracker.onPingResult(true, 0, isOffline = false, timeoutMs = 15_000)
        val misses = listOf(10_000L, 13_000L, 16_000L)
            .map { tracker.onPingResult(false, it, isOffline = false, timeoutMs = 15_000) }
        assertTrue(misses.none { it.serverDown })
        assertTrue(misses.last().reconnecting)
        assertTrue(tracker.onPingResult(false, 25_000, isOffline = false, timeoutMs = 15_000).serverDown)
    }

    @Test
    fun successResetsTheTimeoutWindow() {
        val tracker = HeartbeatTracker()
        tracker.online(false, 20_000)
        assertFalse(tracker.online(true, 25_000).serverUnreachable)
        assertFalse(tracker.online(false, 50_000).serverUnreachable)
        assertFalse(tracker.online(false, 79_999).serverUnreachable)
        assertTrue(tracker.online(false, 80_000).serverUnreachable)
    }

    @Test
    fun dismissingUnreachableSuppressesUntilServerRecovers() {
        val tracker = HeartbeatTracker()
        tracker.online(false, 10_000)
        assertTrue(tracker.online(false, 40_000).serverUnreachable)
        tracker.dismissUnreachable()
        assertFalse(tracker.online(false, 60_000).serverUnreachable)

        tracker.online(true, 70_000)
        tracker.online(false, 90_000)
        assertTrue(tracker.online(false, 120_000).serverUnreachable)
    }

    @Test
    fun serverDownStaysAfterDismissingUntilServerAnswers() {
        val tracker = HeartbeatTracker()
        assertFalse(tracker.online(false, 10_000).serverDown)
        assertTrue(tracker.online(false, 40_000).serverDown)
        tracker.dismissUnreachable()
        val dismissed = tracker.online(false, 60_000)
        assertFalse(dismissed.serverUnreachable)
        assertTrue(dismissed.serverDown)
        assertFalse(tracker.online(true, 70_000).serverDown)
    }

    @Test
    fun reconnectingBeforeTheTimeoutThenDown() {
        val tracker = HeartbeatTracker()
        assertFalse(tracker.online(true, 1_000).reconnecting)
        val failing = tracker.online(false, 10_000)
        assertTrue(failing.reconnecting)
        assertFalse(failing.serverDown)
        val down = tracker.online(false, 40_000)
        assertFalse(down.reconnecting)
        assertTrue(down.serverDown)
        assertFalse(tracker.online(true, 50_000).reconnecting)
    }

    @Test
    fun offlineOnlyReportsReachability() {
        val tracker = HeartbeatTracker()
        assertEquals(HeartbeatState(serverReachable = true), tracker.offline(true, 1_000))
        assertEquals(HeartbeatState(serverReachable = false), tracker.offline(false, 100_000))
    }

    @Test
    fun onlineReportsReachability() {
        val tracker = HeartbeatTracker()
        assertEquals(true, tracker.online(true, 1_000).serverReachable)
        assertEquals(false, tracker.online(false, 2_000).serverReachable)
    }

    @Test
    fun offlineNeverReportsUnreachable() {
        val tracker = HeartbeatTracker()
        assertFalse(tracker.offline(false, 100_000).serverUnreachable)
    }

    @Test
    fun resetStartsANewTimeoutWindow() {
        val tracker = HeartbeatTracker()
        tracker.online(false, 10_000)
        tracker.reset()
        tracker.online(false, 20_000)
        assertFalse(tracker.online(false, 49_999).serverUnreachable)
        assertTrue(tracker.online(false, 50_000).serverUnreachable)
    }

    @Test
    fun pingIntervalScalesWithShortTimeouts() {
        assertEquals(10.seconds, intervalFor(60.seconds))
        assertEquals(10.seconds, intervalFor(20.seconds))
        assertEquals(7.5.seconds, intervalFor(15.seconds))
        assertEquals(3.seconds, intervalFor(4.seconds))
    }
}
