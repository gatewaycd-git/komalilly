// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.errorKindOfText
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.heartbeat.isSignInRefused
import snd.komga.client.KomgaClientFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds

/**
 * fork (19 Dec, integration-test review, item 2): a sign-in service in front of a real Komga (Authelia, Authentik and
 * the like), which the app can't get past: said as such, not as a refused sign-in ("wrong password") or "not a Komga
 * server". Run only with the throwaway servers of work/komga-proxy/up.sh: KOMGA_SSO_REDIRECT_HOST (it sends to its
 * own sign-in page) and KOMGA_SSO_401_HOST (it answers 401 with a page of its own).
 */
class SignInPageInFrontLiveTest {
    private val redirecting = System.getenv("KOMGA_SSO_REDIRECT_HOST")?.trimEnd('/')
    private val refusing = System.getenv("KOMGA_SSO_401_HOST")?.trimEnd('/')

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @AfterTest
    fun stop() = scope.cancel()

    private fun client(host: String) =
        KomgaClientFactory.Builder().ktor(HttpClient(OkHttp)).baseUrl { host }.build().userClient()

    private fun errorFrom(host: String): Throwable {
        val client = client(host)
        return assertNotNull(runCatching { runBlocking { client.getMe() } }.exceptionOrNull(), "$host let the app in")
    }

    private fun check(host: String?) {
        if (host == null) return println("SignInPageInFrontLiveTest: no test server given, nothing asked")
        val e = errorFrom(host)
        assertEquals(ErrorKind.SIGN_IN_PAGE, errorKind(e), "${e::class.simpleName}: ${e.message}")
        assertFalse(isSignInRefused(e), "signing in again can't help")
        // as the download and sync log keeps it
        assertEquals(ErrorKind.SIGN_IN_PAGE, errorKindOfText("${e::class.qualifiedName}: ${e.message}"))
    }

    @Test
    fun aSignInPageThatTheServerSendsToIsSaidAsSuch() = check(redirecting)

    @Test
    fun aSignInServiceAnsweringWithItsOwn401PageIsSaidAsSuch() = check(refusing)

    /** The server check: the app can't get to Komga, as if it were away (the downloads read on); no "sign in again". */
    @Test
    fun theServerCheckTakesASignInPageForAServerOutOfReach() = runBlocking {
        val host = refusing ?: return@runBlocking println("SignInPageInFrontLiveTest: no test server given")
        val client = client(host)
        val heartbeat = ServerHeartbeat(
            ping = { client.getMe() },
            isLoggedIn = MutableStateFlow(true),
            isOffline = MutableStateFlow(false),
            unreachableTimeoutSeconds = MutableStateFlow(5),
            scope = scope,
        ).also { it.start() }
        val state = withTimeoutOrNull(60.seconds) { heartbeat.state.first { it.serverDown } }
        assertNotNull(state, "not out of reach within 60 s: ${heartbeat.state.value}")
        assertFalse(state.signInNeeded, "signing in again can't help")
    }
}
