// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.ui.heartbeat.GoOnline.Notice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** "Go online" from offline mode, by hand and by itself. */
class GoOnlineTest {
    private var serverAnswers = true
    private var offlineMode = true
    private val notices = mutableListOf<Notice>()
    private var loginOpened = 0

    private fun goOnline(checkServer: (suspend () -> Boolean)? = { serverAnswers }) = GoOnline(
        checkServer = checkServer,
        setOfflineMode = { offlineMode = it },
        notify = { notices += it },
        openLogin = { loginOpened++ },
    )

    @Test
    fun byHandWithTheServerAnsweringGoesOnlineAndSignsInAgain() = runTest {
        assertTrue(goOnline().run(automatic = false))

        assertFalse(offlineMode)
        assertEquals(1, loginOpened)
        assertEquals(emptyList(), notices, "no notice: the login screen shows what happened")
    }

    @Test
    fun byHandWithTheServerSilentStaysOfflineWithANotice() = runTest {
        serverAnswers = false

        assertFalse(goOnline().run(automatic = false))

        assertTrue(offlineMode, "a failed attempt must not leave offline mode")
        assertEquals(0, loginOpened, "a failed attempt must not bounce the user to the login screen")
        assertEquals(listOf(Notice.STILL_UNREACHABLE), notices)
    }

    @Test
    fun byItselfWithTheServerSilentStaysOfflineQuietly() = runTest {
        serverAnswers = false

        assertFalse(goOnline().run(automatic = true))

        assertTrue(offlineMode)
        assertEquals(emptyList(), notices, "the automatic return tries again on the next ping, without a notice")
    }

    @Test
    fun byItselfWithTheServerAnsweringSaysSo() = runTest {
        assertTrue(goOnline().run(automatic = true))

        assertFalse(offlineMode)
        assertEquals(1, loginOpened)
        assertEquals(listOf(Notice.BACK_ONLINE), notices)
    }

    @Test
    fun withoutAHeartbeatItGoesOnlineWithoutAsking() = runTest {
        assertTrue(goOnline(checkServer = null).run(automatic = false))
        assertFalse(offlineMode)
        assertEquals(1, loginOpened)
    }

    @Test
    fun aSecondTapWhileCheckingIsIgnored() = runTest {
        val answer = CompletableDeferred<Boolean>()
        var checks = 0
        val steps = goOnline(checkServer = { checks++; answer.await() })

        val first = async { steps.run(automatic = false) }
        runCurrent()
        assertTrue(steps.isChecking.value)
        assertFalse(steps.run(automatic = false), "the second tap does nothing")
        assertEquals(1, checks)

        answer.complete(true)
        assertTrue(first.await())
        assertFalse(steps.isChecking.value)
        assertEquals(1, loginOpened)
    }

    @Test
    fun aCheckThatFailsLetsTheUserTryAgain() = runTest {
        var fail = true
        val steps = goOnline(checkServer = { if (fail) error("no network") else true })

        assertFailsWith<IllegalStateException> { steps.run(automatic = false) }
        assertFalse(steps.isChecking.value, "the Go online button must not stay busy")
        assertTrue(offlineMode)

        fail = false
        assertTrue(steps.run(automatic = false))
    }
}
