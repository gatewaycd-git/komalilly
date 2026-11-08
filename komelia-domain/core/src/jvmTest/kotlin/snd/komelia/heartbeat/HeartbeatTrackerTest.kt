package snd.komelia.heartbeat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class HeartbeatTrackerTest {
    private val timeout = 30_000L

    private fun HeartbeatTracker.online(reachable: Boolean, now: Long) =
        onPingResult(reachable, now, isOffline = false, autoOffline = false, timeoutMs = timeout)

    private fun HeartbeatTracker.offline(reachable: Boolean, now: Long, auto: Boolean = true) =
        onPingResult(reachable, now, isOffline = true, autoOffline = auto, timeoutMs = timeout)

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
    fun serverBackIsOfferedOnlyAfterAutomaticOffline() {
        val tracker = HeartbeatTracker(0)
        assertTrue(tracker.offline(true, 1_000, auto = true).serverBack)
        assertFalse(tracker.offline(true, 1_000, auto = false).serverBack)
        assertFalse(tracker.offline(false, 1_000, auto = true).serverBack)
    }

    @Test
    fun dismissingServerBackSuppressesUntilServerGoesAwayAgain() {
        val tracker = HeartbeatTracker(0)
        assertTrue(tracker.offline(true, 1_000).serverBack)
        tracker.dismissServerBack()
        assertFalse(tracker.offline(true, 2_000).serverBack)

        tracker.offline(false, 3_000)
        assertTrue(tracker.offline(true, 4_000).serverBack)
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
