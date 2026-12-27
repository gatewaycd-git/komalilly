// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_behind_cloudflare
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_incomplete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_need_key
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_read_by_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_taken
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_headers_unnamed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_taken_in_front
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_token_incomplete
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import snd.komelia.http.ApiKeyStore
import snd.komelia.http.FrontService
import snd.komelia.http.HeaderEntry
import snd.komelia.http.ServerSessions
import snd.komelia.settings.SecretsRepository
import snd.komelia.ui.vm.passwordTakenInFront
import snd.komelia.ui.vm.refusedSignIn
import snd.komelia.ui.vm.refusedWith
import snd.komelia.ui.vm.signInPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** fork (27 Dec): the sign-in form's extra headers: what is said of them, and when they are used and kept. */
class LoginHeadersTest {
    private val home = "https://komga.home"
    private val secrets = Secrets()
    private val sessions = ServerSessions(secrets)
    private val headers = LoginHeaders(ApiKeyStore(MutableStateFlow(home), sessions))

    private suspend fun said(withPassword: Boolean, vararg typed: HeaderEntry): String? {
        headers.entries.value = typed.toList()
        return headers.problem(withPassword)
    }

    private suspend fun text(resource: StringResource, vararg args: Any) = getString(resource, *args)

    @Test
    fun whatCantBeSentIsSaidInWords() = runBlocking {
        assertNull(said(true))
        assertNull(said(true, HeaderEntry("X-Id", "1"), HeaderEntry()))
        assertEquals(text(Res.string.login_headers_incomplete, "X-Id"), said(true, HeaderEntry("X-Id", "")))
        assertEquals(text(Res.string.login_headers_unnamed), said(true, HeaderEntry("", "1")))
        assertEquals(text(Res.string.login_headers_taken, "Cookie"), said(true, HeaderEntry("Cookie", "1")))
        val inThePasswordsPlace = HeaderEntry("Authorization", "Basic x")
        assertEquals(text(Res.string.login_headers_need_key), said(true, inThePasswordsPlace))
        assertNull(said(false, inThePasswordsPlace), "a service that takes it off leaves room for an API key")
        assertEquals(
            text(Res.string.login_token_incomplete), said(true, *FrontService.CLOUDFLARE.emptyHeaders().toTypedArray())
        )
    }

    @Test
    fun whoRefusedIsSaidInWords() = runBlocking {
        assertEquals(text(Res.string.login_sign_in_page, home), headers.errorText(signInPage, home, true))
        val taken = text(Res.string.login_password_taken_in_front, home)
        assertEquals(taken, headers.errorText(passwordTakenInFront, home, withPassword = true))
        assertNull(headers.errorText(passwordTakenInFront, home, withPassword = false))
        assertNull(headers.errorText(refusedSignIn, home, withPassword = true), "Komga's own refusal")

        headers.entries.value = listOf(HeaderEntry("Authorization", "Basic x"))
        headers.during(home) {
            assertEquals(text(Res.string.login_headers_read_by_komga), headers.errorText(refusedSignIn, home, false))
            assertEquals(text(Res.string.login_headers_refused, home), headers.errorText(signInPage, home, true))
            false
        }
    }

    @Test
    fun aServerBehindCloudflareChoosesItByItself() = runBlocking {
        val sentAway = refusedWith(
            type = null, status = 302, location = "https://a-team.cloudflareaccess.com/cdn-cgi/access/login/komga.home"
        )
        assertEquals(text(Res.string.login_behind_cloudflare, home), headers.errorText(sentAway, home, true))
        assertEquals(FrontService.CLOUDFLARE, FrontService.of(headers.entries.value))
        // what they typed themselves stays
        headers.entries.value = listOf(HeaderEntry("X-Id", "1"))
        headers.errorText(sentAway, home, true)
        assertEquals(listOf(HeaderEntry("X-Id", "1")), headers.entries.value)
    }

    @Test
    fun theyAreKeptOnceTheyWorkAndOnlyIfAgreed() = runBlocking {
        headers.entries.value = listOf(HeaderEntry("X-Id", "1"))
        headers.during(home) { true }
        assertEquals(mapOf("X-Id" to "1"), sessions.session(home).front?.headers)
        assertEquals(emptyMap(), secrets.kept, "nobody agreed")

        sessions.session(home).keep(true)
        headers.during(home) { true }
        assertEquals(mapOf("X-Id" to "1"), ServerSessions(secrets).load(home).front?.headers)

        // taken off the form, they're gone here too
        headers.entries.value = emptyList()
        headers.during(home) { true }
        assertEquals(emptyMap(), secrets.kept)
        assertNull(sessions.session(home).front)
    }

    @Test
    fun aSignInThatIsCanceledPutsBackWhatWasUsed() = runBlocking {
        headers.entries.value = listOf(HeaderEntry("X-Id", "good"))
        headers.during(home) { true }
        headers.entries.value = listOf(HeaderEntry("X-Id", "other"))
        assertFailsWith<CancellationException> { headers.during(home) { throw CancellationException("canceled") } }
        assertEquals(mapOf("X-Id" to "good"), sessions.session(home).front?.headers)
    }

    private class Secrets : SecretsRepository {
        val kept = mutableMapOf<String, String>()
        override suspend fun getCookie(url: String): String? = null
        override suspend fun setCookie(url: String, cookie: String) = Unit
        override suspend fun deleteCookie(url: String) = Unit
        override suspend fun getApiKey(url: String): String? = null
        override suspend fun setApiKey(url: String, apiKey: String) = Unit
        override suspend fun deleteApiKey(url: String) = Unit
        override suspend fun getSecret(name: String) = kept[name]
        override suspend fun setSecret(name: String, value: String) { kept[name] = value }
        override suspend fun deleteSecret(name: String) { kept.remove(name) }
    }
}
