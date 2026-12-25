// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import io.ktor.client.request.get
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The heartbeat loop on a virtual clock: when the app decides the server is down, what it does while offline,
 * and what a single "Go online" check reports.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerHeartbeatTest {
    private val loggedIn = MutableStateFlow(true)
    private val offline = MutableStateFlow(false)
    private val timeoutSeconds = MutableStateFlow(30)
    private val visible = MutableStateFlow(true)

    /** What the fake server does when pinged; null answers. */
    private var pingFailure: Throwable? = null
    private var hang = false

    /** fork: only the next ping hangs (a kept-alive connection the network dropped); the one after it answers. */
    private var hangOnce = false
    private var idleConnectionDrops = 0

    /** fork: how long the fake server takes to answer, in seconds. */
    private var answerSeconds = 0
    private var pings = 0

    private fun TestScope.heartbeat() = ServerHeartbeat(
        ping = {
            pings++
            if (answerSeconds > 0) kotlinx.coroutines.delay(answerSeconds.seconds)
            if (hang) awaitCancellation()
            if (hangOnce) {
                hangOnce = false
                awaitCancellation()
            }
            pingFailure?.let { throw it }
        },
        isLoggedIn = loggedIn,
        isOffline = offline,
        unreachableTimeoutSeconds = timeoutSeconds,
        scope = backgroundScope,
        isVisible = visible,
        nowMs = { testScheduler.currentTime },
        dropIdleConnections = { idleConnectionDrops++ },
    )

    private fun TestScope.started() = heartbeat().also {
        it.start()
        runCurrent()
    }

    /** Moves the clock and runs everything due up to and including the new time. */
    private fun TestScope.wait(seconds: Int) {
        advanceTimeBy(seconds.seconds)
        runCurrent()
    }

    @Test
    fun answeringServerIsReportedReachable() = runTest {
        val heartbeat = started()
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value)
    }

    /**
     * 25 Dec: with a refused sign-in the app reads from the device until it's renewed, and signing in asked the device
     * too: it waited for the server's own answer, which was only asked for once signed in.
     */
    @Test
    fun aRefusedSignInIsForgottenWhileSigningIn() = runTest {
        pingFailure = refused()
        val heartbeat = started()
        assertTrue(heartbeat.state.value.signInNeeded)

        val signIn = async {
            heartbeat.duringSignIn {
                heartbeat.state.first { !it.signInNeeded && !it.serverDown } // what the server's own answer waits for
                delay(25.seconds) // checks go on meanwhile, and are still refused
                assertFalse(heartbeat.state.value.signInNeeded)
                pingFailure = null
            }
        }
        wait(25)
        signIn.await()
        runCurrent()
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value, "asked again at once")
    }

    @Test
    fun aSignInThatFailsLeavesItNeeded() = runTest {
        pingFailure = refused()
        val heartbeat = started()
        assertFailsWith<IllegalArgumentException> {
            heartbeat.duringSignIn { throw IllegalArgumentException("the wrong password") }
        }
        runCurrent()
        assertTrue(heartbeat.state.value.signInNeeded)
    }

    /** The answer to it is from before the sign-in. */
    @Test
    fun aCheckThatWasGoingOnWhenTheSignInEndedDoesntCount() = runTest {
        val heartbeat = started()
        answerSeconds = 2
        pingFailure = refused()
        wait(10) // the next check begins, and takes 2 s
        heartbeat.duringSignIn { delay(1.seconds) }
        wait(1)
        assertFalse(heartbeat.state.value.signInNeeded, "refused, but asked before the sign-in was there")
        pingFailure = null
        wait(2)
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value, "asked again at once")
    }

    /** Adding another server while the one used before is down: its state isn't the new one's. */
    @Test
    fun aServerThatIsDownIsForgottenWhileSigningIn() = runTest {
        pingFailure = IOException("gone")
        val heartbeat = started()
        wait(60)
        assertTrue(heartbeat.state.value.serverDown)
        heartbeat.duringSignIn { assertFalse(heartbeat.state.value.serverDown) }
    }

    @Test
    fun aServerThatAnswersSlowlyTwiceInARowIsSlowUntilItAnswersQuickly() = runTest {
        answerSeconds = 4
        val heartbeat = started()
        wait(4)
        assertFalse(heartbeat.state.value.slow, "one slow answer can be a hiccup")
        wait(14) // the next check 10 s later, 4 s to answer
        assertTrue(heartbeat.state.value.slow)
        assertEquals(true, heartbeat.state.value.serverReachable)
        answerSeconds = 2 // between quick and slow: stays as it was
        wait(12)
        assertTrue(heartbeat.state.value.slow)
        answerSeconds = 0
        wait(10)
        assertFalse(heartbeat.state.value.slow)
    }

    @Test
    fun aServerThatStopsAnsweringIsNoLongerSlowButRetrying() = runTest {
        answerSeconds = 4
        val heartbeat = started()
        wait(18)
        assertTrue(heartbeat.state.value.slow)
        pingFailure = java.io.IOException("gone")
        answerSeconds = 0
        wait(10)
        assertFalse(heartbeat.state.value.slow)
        assertTrue(heartbeat.state.value.reconnecting)
    }

    @Test
    fun aRefusedSignInIsSaidUntilItWorksAgain() = runTest {
        pingFailure = refused()
        val heartbeat = started()
        assertEquals(HeartbeatState(serverReachable = true, signInNeeded = true), heartbeat.state.value)

        pingFailure = IOException("down")
        wait(15)
        assertEquals(false, heartbeat.state.value.signInNeeded, "not known while it doesn't answer")

        pingFailure = null
        wait(15)
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value)
    }

    @Test
    fun offlineARefusedSignInIsNotAsked() = runTest {
        offline.value = true
        pingFailure = refused()
        val heartbeat = started()
        assertEquals(false, heartbeat.state.value.signInNeeded)
    }

    /** What a real client throws for a server that answers 401. */
    private fun refused(): Throwable {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { it.sendResponseHeaders(401, -1); it.close() }
        server.start()
        return try {
            kotlinx.coroutines.runBlocking {
                val client = io.ktor.client.HttpClient { expectSuccess = true }
                runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun nothingIsPingedWhileLoggedOut() = runTest {
        loggedIn.value = false
        val heartbeat = started()
        wait(120)
        assertEquals(0, pings)
        assertEquals(HeartbeatState(), heartbeat.state.value)
    }

    @Test
    fun silentServerIsRetriedThenReportedDownAfterTheTimeout() = runTest {
        pingFailure = IOException("connection refused")
        val heartbeat = started()

        assertTrue(heartbeat.state.value.reconnecting)
        wait(29)
        assertTrue(heartbeat.state.value.reconnecting)
        assertFalse(heartbeat.state.value.serverDown)
        assertFalse(heartbeat.state.value.serverUnreachable)

        wait(1)
        assertTrue(heartbeat.state.value.serverDown)
        assertTrue(heartbeat.state.value.serverUnreachable, "the offline offer should be up")
        assertFalse(heartbeat.state.value.reconnecting)
    }

    @Test
    fun shortTimeoutIsNoticedInTime() = runTest {
        timeoutSeconds.value = 6
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        wait(6)
        assertTrue(heartbeat.state.value.serverDown)
    }

    @Test
    fun serverComingBackClearsTheDownState() = runTest {
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        wait(30)
        assertTrue(heartbeat.state.value.serverDown)

        pingFailure = null
        wait(10)
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value)
    }

    @Test
    fun hangingServerCountsAsNotAnswering() = runTest {
        hang = true
        val heartbeat = started()
        wait(11) // 8 s, then 3 s for the second ask
        assertEquals(false, heartbeat.state.value.serverReachable)
        // misses end at 11, 32 and 53 s (10 s apart, 11 s each); the 30 s count from the first is past at the third
        wait(41)
        assertFalse(heartbeat.state.value.serverDown)
        wait(1)
        assertTrue(heartbeat.state.value.serverDown)
    }

    /** Opening a downloaded book right after the server went away: the last answer, from before, doesn't count. */
    @Test
    fun aServerThatJustWentAwayIsWaitedForUntilItCountsAsDown() = runTest {
        val heartbeat = started()
        assertEquals(true, heartbeat.state.value.serverReachable)
        pingFailure = IOException("connection refused")

        val waiting = async { heartbeat.waitUntilUpOrDown() }
        runCurrent()
        assertFalse(waiting.isCompleted, "it still went by the answer from before")
        wait(40)
        assertTrue(waiting.isCompleted)
        assertTrue(heartbeat.state.value.serverDown)
    }

    @Test
    fun aServerThatAnswersAfterAllIsntWaitedFor() = runTest {
        val heartbeat = started()

        withTimeout(1.seconds) { heartbeat.waitUntilUpOrDown() }
        assertFalse(heartbeat.state.value.serverDown)
    }

    @Test
    fun keepWaitingHidesTheOfferButNotTheDownBar() = runTest {
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        wait(30)

        heartbeat.dismissUnreachable()
        assertFalse(heartbeat.state.value.serverUnreachable)
        assertTrue(heartbeat.state.value.serverDown)

        wait(60)
        assertFalse(heartbeat.state.value.serverUnreachable, "the offer came back by itself")
        assertTrue(heartbeat.state.value.serverDown)

        heartbeat.reofferUnreachable()
        assertTrue(heartbeat.state.value.serverUnreachable)
    }

    @Test
    fun reofferingDoesNothingWhileTheServerIsUp() = runTest {
        val heartbeat = started()
        heartbeat.reofferUnreachable()
        assertFalse(heartbeat.state.value.serverUnreachable)
    }

    @Test
    fun offlineModeNeverOffersAnythingAndPingsSlowly() = runTest {
        offline.value = true
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        assertEquals(1, pings)

        wait(29)
        assertEquals(1, pings)
        wait(31)
        assertEquals(3, pings)
        wait(600)
        assertEquals(HeartbeatState(serverReachable = false), heartbeat.state.value)

        pingFailure = null
        wait(30)
        assertEquals(HeartbeatState(serverReachable = true), heartbeat.state.value)
        assertTrue(offline.value, "the heartbeat must never switch back online by itself")
    }

    @Test
    fun switchingModeStartsTheOutageClockAfresh() = runTest {
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        wait(30)
        assertTrue(heartbeat.state.value.serverDown)

        offline.value = true
        runCurrent()
        assertFalse(heartbeat.state.value.serverDown)

        offline.value = false
        runCurrent()
        assertFalse(heartbeat.state.value.serverDown, "back online: the server gets a fresh retry phase")
        assertTrue(heartbeat.state.value.reconnecting)
        wait(30)
        assertTrue(heartbeat.state.value.serverDown)
    }

    @Test
    fun loggingOutStopsThePingsAndClearsTheState() = runTest {
        pingFailure = IOException("connection refused")
        val heartbeat = started()
        wait(30)

        loggedIn.value = false
        runCurrent()
        val pingsAtLogout = pings
        wait(120)
        assertEquals(pingsAtLogout, pings)
        assertEquals(HeartbeatState(), heartbeat.state.value)
    }

    @Test
    fun autoOfflineLastsUntilTheUserGoesBackOnline() = runTest {
        val heartbeat = started()

        // "Go offline" marks the session before the offline flag is stored
        heartbeat.markAutoOffline()
        runCurrent()
        assertTrue(heartbeat.isAutoOffline.value, "cleared before offline mode even started")

        offline.value = true
        runCurrent()
        assertTrue(heartbeat.isAutoOffline.value)

        offline.value = false
        runCurrent()
        assertFalse(heartbeat.isAutoOffline.value)
    }

    @Test
    fun startupOfflineReturnsOnlineByItselfUntilOnlineAgain() = runTest {
        val heartbeat = started()
        heartbeat.markStartupOffline()
        offline.value = true
        runCurrent()
        assertTrue(heartbeat.returnsOnlineByItself.value)

        offline.value = false
        runCurrent()
        assertFalse(heartbeat.returnsOnlineByItself.value)
    }

    @Test
    fun goingOfflineFromTheDialogDoesNotReturnByItself() = runTest {
        val heartbeat = started()
        heartbeat.markAutoOffline()
        offline.value = true
        runCurrent()
        assertFalse(heartbeat.returnsOnlineByItself.value)
    }

    @Test
    fun wakingUpPingsAtOnceThenEveryFewSecondsForAWhile() = runTest {
        offline.value = true
        val heartbeat = started()
        val afterStart = pings
        wait(10)
        assertEquals(afterStart, pings, "offline pings only every 30 seconds")

        heartbeat.wake()
        runCurrent()
        assertEquals(afterStart + 1, pings, "a wake-up pings right away")
        wait(3)
        assertEquals(afterStart + 2, pings, "then every 3 seconds")
        wait(30)
        val afterFast = pings
        wait(10)
        assertEquals(afterFast, pings, "back to the slow pace after half a minute")
    }

    @Test
    fun aServerBackAfterWakingUpIsSeenWithinSeconds() = runTest {
        offline.value = true
        pingFailure = IOException("no network yet")
        val heartbeat = started()
        heartbeat.wake()
        runCurrent()
        assertEquals(false, heartbeat.state.value.serverReachable)

        pingFailure = null // Wi-Fi reconnected
        wait(3)
        assertEquals(true, heartbeat.state.value.serverReachable)
    }

    @Test
    fun goingOfflineByHandIsNotAutoOffline() = runTest {
        val heartbeat = started()
        offline.value = true
        runCurrent()
        assertFalse(heartbeat.isAutoOffline.value)
    }

    @Test
    fun checkNowReportsWhetherTheServerAnswers() = runTest {
        val heartbeat = heartbeat()
        assertNull(heartbeat.state.value.serverReachable)

        assertTrue(heartbeat.checkNow())
        assertEquals(true, heartbeat.state.value.serverReachable)

        pingFailure = IOException("connection refused")
        assertFalse(heartbeat.checkNow())
        assertEquals(false, heartbeat.state.value.serverReachable)

        pingFailure = null
        hang = true
        assertFalse(heartbeat.checkNow(), "a server that never answers must not block Go online forever")
        assertEquals(11_000, testScheduler.currentTime, "8 s, then 3 s for the second ask")
    }

    /** A ping that hangs (a dropped kept-alive connection) is asked once more at once, and that answer counts. */
    @Test
    fun aPingThatHangsOnceIsAskedAgainAtOnce() = runTest {
        val heartbeat = heartbeat()
        hangOnce = true
        assertTrue(heartbeat.checkNow())
        assertEquals(8_000, testScheduler.currentTime)
        assertEquals(2, pings)
        assertEquals(1, idleConnectionDrops, "the idle connections are closed before asking again")
        assertEquals(true, heartbeat.state.value.serverReachable)
        assertFalse(heartbeat.state.value.reconnecting)
    }

    @Test
    fun onlyNetworkFailuresMeanTheServerIsUnreachable() {
        assertTrue(isServerUnreachable(IOException("connection refused")))
        assertTrue(isServerUnreachable(java.net.UnknownHostException("komga.example")))
        assertTrue(isServerUnreachable(HttpRequestTimeoutException("http://komga.example", 8000L)))
        assertFalse(isServerUnreachable(IllegalStateException("bad response body")))
    }

    @Test
    fun pingIntervalFollowsTheTimeout() {
        assertEquals(10.seconds, intervalFor(60.seconds))
        assertEquals(10.seconds, intervalFor(20.seconds))
        assertEquals(5.seconds, intervalFor(10.seconds))
        assertEquals(3.seconds, intervalFor(6.seconds))
        assertEquals(3.seconds, intervalFor(1.seconds))
    }

    @Test
    fun `nothing is asked while the app isn't on screen, and at once when it's back`() = runTest {
        started()
        visible.value = false
        wait(10)
        val before = pings
        wait(3600)
        assertEquals(before, pings, "asked while hidden")
        visible.value = true
        runCurrent()
        assertEquals(before + 1, pings, "asked when back")
        wait(30)
        assertTrue(pings > before + 2, "and then as before")
    }

    @Test
    fun `one missed answer right after a long pause isn't an outage`() = runTest {
        val heartbeat = started()
        visible.value = false
        wait(3600)
        pingFailure = IOException("Wi-Fi is still connecting")
        visible.value = true
        runCurrent()
        assertFalse(heartbeat.state.value.serverDown)
        assertTrue(heartbeat.state.value.reconnecting)
        wait(60)
        assertTrue(heartbeat.state.value.serverDown, "it still is one when it lasts")
    }

    @Test
    fun `a server that was down before the pause still is after it`() = runTest {
        val heartbeat = started()
        pingFailure = IOException("down")
        wait(60)
        assertTrue(heartbeat.state.value.serverDown)
        visible.value = false
        wait(600)
        visible.value = true
        runCurrent()
        assertTrue(heartbeat.state.value.serverDown)
        pingFailure = null
        wait(30)
        assertFalse(heartbeat.state.value.serverDown)
    }

    @Test
    fun `a wake-up while hidden doesn't ask`() = runTest {
        val heartbeat = started()
        visible.value = false
        wait(30)
        val before = pings
        heartbeat.wake()
        wait(60)
        assertEquals(before, pings)
    }
}
