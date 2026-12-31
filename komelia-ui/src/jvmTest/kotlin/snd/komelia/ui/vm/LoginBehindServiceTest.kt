// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.certificate_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_page_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_page
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import snd.komelia.http.HeaderEntry
import snd.komelia.http.ServerSessions
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.LoadState
import snd.komelia.ui.login.LoginViewModel
import snd.webview.compose.SignInPageEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** fork (27 Dec): signing in to a server behind a sign-in service: with its token, or on its page. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginBehindServiceTest : LoginViewModelHarness() {
    private fun TestScope.formBehindAService(): LoginViewModel {
        answers["https://komga.home"] = user("ann", "ann@example.org")
        token = mapOf("X-Id" to "id", "X-Secret" to "secret")
        val login = login()
        login.initialize(hasLanPermission = true)
        login.url.value = "https://komga.home"
        login.user.value = "ann@example.org"
        login.password.value = "password"
        login.keepSignedIn.value = true
        return login
    }

    private val rightToken = listOf(HeaderEntry("X-Id: ", "id"), HeaderEntry("X-Secret", " secret "), HeaderEntry())

    @Test
    fun `the token's headers open the server, and are kept with the sign-in`() = runTest {
        val login = formBehindAService()
        login.loginWithCredentials()
        assertEquals(getString(Res.string.login_sign_in_page, "https://komga.home"), login.message())

        login.headers.entries.value = rightToken
        login.loginWithCredentials()
        login.isSigningIn.first { !it }

        assertNull(login.userLoginError.value)
        assertEquals(token, ServerSessions(secrets).load("https://komga.home").front?.headers, "at the next start too")
    }

    @Test
    fun `a token the service doesn't take is said to be that, and isn't kept`() = runTest {
        val login = formBehindAService()
        login.headers.entries.value = listOf(HeaderEntry("X-Id", "id"), HeaderEntry("X-Secret", "mistyped"))
        login.loginWithCredentials()

        assertEquals(getString(Res.string.login_headers_refused, "https://komga.home"), login.message())
        assertNull(sessions.session("https://komga.home").front)
        assertEquals(emptyMap(), keptSecrets)
        assertEquals(2, login.headers.entries.value.size, "still there to correct")
    }

    @Test
    fun `the token known for a server is filled in, and never goes to another address`() = runTest {
        token = mapOf("X-Id" to "id")
        keptSecrets["front:https://komga.home"] = """{"headers":{"X-Id":"id"}}"""
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true, OfflineMediaServer(url = "https://komga.home"))
        assertEquals(listOf(HeaderEntry("X-Id", "id")), login.headers.entries.first { it.isNotEmpty() })

        login.addressChanged("https://other.home")
        assertEquals(emptyList(), login.headers.entries.value)
        login.addressChanged("https://komga.home/")
        assertEquals(listOf(HeaderEntry("X-Id", "id")), login.headers.entries.value, "a typo corrected brings it back")
    }

    @Test
    fun `the service's page opens, and past it what was typed signs in`() = runTest {
        hasBrowser = true
        val login = formBehindAService().also { token = null; gate = "open" }
        login.loginWithCredentials()
        assertEquals("https://komga.home", login.page.shown.first { it != null }?.address)

        // a page of the service's own under the server's address
        login.onPageEvent(SignInPageEvent.AtServer(mapOf("gate" to "empty"), emptyMap()))
        assertNotNull(login.page.shown.value)
        val portals = mapOf("https://sso.home" to mapOf("portal" to "1"))
        login.onPageEvent(SignInPageEvent.AtServer(mapOf("gate" to "open"), portals))
        login.page.shown.first { it == null }
        login.isSigningIn.first { !it }
        assertNull(login.userLoginError.first { it == null })
        assertEquals(mapOf("gate" to "open"), ServerSessions(secrets).load("https://komga.home").front?.cookies)
    }

    @Test
    fun `the page closed or not loading, the form offers it again`() = runTest {
        hasBrowser = true
        val login = formBehindAService().also { token = null; gate = "open" }
        login.loginWithCredentials()
        login.page.shown.first { it != null }
        login.page.close()
        assertTrue(login.page.offered.value)

        login.openPage()
        login.page.shown.first { it != null }
        login.onPageEvent(SignInPageEvent.Failed)
        assertNull(login.page.shown.value)
        assertEquals(getString(Res.string.login_page_failed), login.userLoginError.first { it != null && "load" in it })
        assertTrue(login.page.offered.value)

        login.openPage()
        login.page.shown.first { it != null }
        login.onPageEvent(SignInPageEvent.CertificateRefused)
        val words = getString(Res.string.certificate_refused)
        assertEquals(words, login.userLoginError.first { it != null && "ertificate" in it })
        assertNull(login.page.shown.value)
        assertEquals(1, passwordsTried.size, "nothing was sent again")
    }

    /** Signed in there before; then the service's session ran out, and its own cookies didn't renew it. */
    private suspend fun TestScope.signInAgain(komgaStillKnows: Boolean): LoginViewModel {
        hasBrowser = true
        val server = usedLast("https://komga.home", "ann@example.org")
        answers["https://komga.home"] = user("ann", "ann@example.org")
        if (!komgaStillKnows) refusing += "https://komga.home"
        gate = "open"
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true, signInTo = server)
        login.page.shown.first { it != null }
        return login
    }

    @Test
    fun `signing in again goes straight to the service's page, and needs no password after it`() = runTest {
        val login = signInAgain(komgaStillKnows = true)
        login.onPageEvent(SignInPageEvent.AtServer(mapOf("gate" to "open"), emptyMap()))
        assertTrue(login.state.first { it is LoadState.Success } is LoadState.Success)
        assertEquals(listOf("https://komga.home"), switchedTo)
        assertEquals(emptyList(), passwordsTried)
        assertEquals(mapOf("gate" to "open"), sessions.session("https://komga.home").front?.cookies)
    }

    @Test
    fun `with Komga's sign-in run out as well, the form asks for it, filled in`() = runTest {
        val login = signInAgain(komgaStillKnows = false)
        login.onPageEvent(SignInPageEvent.AtServer(mapOf("gate" to "open"), emptyMap()))
        login.page.shown.first { it == null }
        login.userLoginError.first { it == null }
        assertEquals("https://komga.home" to "ann@example.org", login.url.value to login.user.value)
        assertEquals(emptyList(), passwordsTried, "an empty password isn't sent")

        refusing.clear()
        login.password.value = "password"
        login.loginWithCredentials()
        login.state.first { it is LoadState.Success }
        assertEquals(listOf("password"), passwordsTried)
    }

    @Test
    fun `signing in again where no service is in the way opens no page`() = runTest {
        hasBrowser = true
        val server = usedLast("https://komga.home", "ann@example.org")
        refusing += "https://komga.home"
        val login = login()
        login.initialize(hasLanPermission = true, addingServer = true, signInTo = server)
        login.settled()
        assertNull(login.page.shown.value)
        assertNull(login.userLoginError.value)
    }
}
