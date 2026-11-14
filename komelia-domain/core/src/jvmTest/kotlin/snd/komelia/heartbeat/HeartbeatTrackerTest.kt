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
        val tracker = HeartbeatTracker(0)
        assertFalse(tracker.online(false, 10_000).serverUnreachable)
        assertFalse(tracker.online(false, 29_999).serverUnreachable)
    }

    @Test
    fun onlineFailuresPastTimeoutAreReported() {
        val tracker = HeartbeatTracker(0)
        assertTrue(tracker.online(false, 30_000).serverUnreachable)
    }

    @Test
    fun successResetsTheTimeoutWindow() {
        val tracker = HeartbeatTracker(0)
        tracker.online(false, 20_000)
        assertFalse(tracker.online(true, 25_000).serverUnreachable)
        assertFalse(tracker.online(false, 50_000).serverUnreachable)
        assertTrue(tracker.online(false, 55_000).serverUnreachable)
    }

    @Test
    fun dismissingUnreachableSuppressesUntilServerRecovers() {
        val tracker = HeartbeatTracker(0)
        assertTrue(tracker.online(false, 30_000).serverUnreachable)
        tracker.dismissUnreachable()
        assertFalse(tracker.online(false, 60_000).serverUnreachable)

        tracker.online(true, 70_000)
        assertTrue(tracker.online(false, 100_000).serverUnreachable)
    }

    @Test
    fun serverDownStaysAfterDismissingUntilServerAnswers() {
        val tracker = HeartbeatTracker(0)
        assertFalse(tracker.online(false, 10_000).serverDown)
        assertTrue(tracker.online(false, 30_000).serverDown)
        tracker.dismissUnreachable()
        val dismissed = tracker.online(false, 60_000)
        assertFalse(dismissed.serverUnreachable)
        assertTrue(dismissed.serverDown)
        assertFalse(tracker.online(true, 70_000).serverDown)
    }

    @Test
    fun reconnectingBeforeTheTimeoutThenDown() {
        val tracker = HeartbeatTracker(0)
        assertFalse(tracker.online(true, 1_000).reconnecting)
        val failing = tracker.online(false, 10_000)
        assertTrue(failing.reconnecting)
        assertFalse(failing.serverDown)
        val down = tracker.online(false, 31_000)
        assertFalse(down.reconnecting)
        assertTrue(down.serverDown)
        assertFalse(tracker.online(true, 40_000).reconnecting)
    }

    @Test
    fun offlineOnlyReportsReachability() {
        val tracker = HeartbeatTracker(0)
        assertEquals(HeartbeatState(serverReachable = true), tracker.offline(true, 1_000))
        assertEquals(HeartbeatState(serverReachable = false), tracker.offline(false, 100_000))
    }

    @Test
    fun onlineReportsReachability() {
        val tracker = HeartbeatTracker(0)
        assertEquals(true, tracker.online(true, 1_000).serverReachable)
        assertEquals(false, tracker.online(false, 2_000).serverReachable)
    }

    @Test
    fun offlineNeverReportsUnreachable() {
        val tracker = HeartbeatTracker(0)
        assertFalse(tracker.offline(false, 100_000).serverUnreachable)
    }

    @Test
    fun resetStartsANewTimeoutWindow() {
        val tracker = HeartbeatTracker(0)
        tracker.reset(100_000)
        assertFalse(tracker.online(false, 120_000).serverUnreachable)
        assertTrue(tracker.online(false, 130_000).serverUnreachable)
    }

    @Test
    fun pingIntervalScalesWithShortTimeouts() {
        assertEquals(10.seconds, intervalFor(60.seconds))
        assertEquals(10.seconds, intervalFor(20.seconds))
        assertEquals(7.5.seconds, intervalFor(15.seconds))
        assertEquals(3.seconds, intervalFor(4.seconds))
    }
}
