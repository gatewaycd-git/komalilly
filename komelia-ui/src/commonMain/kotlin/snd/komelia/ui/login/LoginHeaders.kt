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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_page_in_front
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_taken_in_front
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_sign_in_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_token_incomplete
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import snd.komelia.heartbeat.isSignInRefused
import snd.komelia.http.ApiKeyStore
import snd.komelia.http.FrontService
import snd.komelia.http.HeaderEntry
import snd.komelia.http.TypedHeaders
import snd.komelia.http.checkHeaders
import snd.komelia.http.isPasswordTakenInFront
import snd.komelia.http.takePasswordsPlace
import snd.komelia.offline.isSignInPageInFront
import snd.webview.compose.signInPageIsAvailable

/** The sign-in form's extra headers: the token of a sign-in service in front of the server. */
class LoginHeaders(
    private val apiKeyStore: ApiKeyStore,
    private val pageIsAvailable: () -> Boolean = ::signInPageIsAvailable,
) {
    val entries = MutableStateFlow<List<HeaderEntry>>(emptyList())

    /** What was filled in, and for which address: a token never goes along to another one typed after it. */
    private var filledFor = ""
    private var filled = emptyList<HeaderEntry>()

    /** The headers known for [address] are filled in. */
    suspend fun fill(address: String) {
        filled = apiKeyStore.frontHeaders(address).map { (name, value) -> HeaderEntry(name, value) }
        filledFor = address
        entries.value = filled
    }

    /** [address] is on the form now: what was filled in for another goes, and is back with that one. */
    fun addressChanged(address: String) {
        if (filled.isEmpty()) return
        val itsOwn = sameAddress(address, filledFor)
        if (itsOwn && entries.value.isEmpty()) entries.value = filled
        else if (!itsOwn && entries.value == filled) entries.value = emptyList()
    }

    /** What is wrong with what was typed, in words; null: it can be tried. */
    suspend fun problem(withPassword: Boolean): String? = when (val typed = checkHeaders(entries.value)) {
        is TypedHeaders.Taken -> getString(Res.string.login_headers_taken, typed.name)
        is TypedHeaders.Incomplete ->
            if (FrontService.of(entries.value) != FrontService.OTHER) getString(Res.string.login_token_incomplete)
            else if (typed.name.isEmpty()) getString(Res.string.login_headers_unnamed)
            else getString(Res.string.login_headers_incomplete, typed.name)

        is TypedHeaders.Fine ->
            if (withPassword && typed.headers.takePasswordsPlace()) getString(Res.string.login_headers_need_key)
            else null
    }

    /** [signIn], which returns whether it worked, with the typed headers: else those used before are back. */
    suspend fun during(address: String, signIn: suspend () -> Boolean) {
        val typed = (checkHeaders(entries.value) as? TypedHeaders.Fine)?.headers.orEmpty()
        val before = apiKeyStore.tryFrontHeaders(address, typed)
        var worked = false
        try {
            worked = signIn()
        } finally {
            withContext(NonCancellable) {
                if (worked) apiKeyStore.keepFront(address) else apiKeyStore.putFrontBack(address, before)
            }
        }
    }

    /** What a sign-in service in front of [address] has to do with [e], in words; null: nothing. */
    suspend fun errorText(e: Throwable, address: String, withPassword: Boolean): String? {
        val sent = apiKeyStore.frontHeaders(address)
        return when {
            isSignInPageInFront(e) && sent.isNotEmpty() -> getString(Res.string.login_headers_refused, address)
            isSignInPageInFront(e) && pageIsAvailable() -> getString(Res.string.login_page_in_front, address)
            isSignInPageInFront(e) && FrontService.thatAnswered(e) == FrontService.CLOUDFLARE -> {
                // chosen for them: only the token is left to fill in
                if (entries.value.isEmpty()) entries.value = FrontService.CLOUDFLARE.emptyHeaders()
                getString(Res.string.login_behind_cloudflare, address)
            }

            isSignInPageInFront(e) -> getString(Res.string.login_sign_in_page, address)
            withPassword && isPasswordTakenInFront(e) -> getString(Res.string.login_password_taken_in_front, address)
            !withPassword && isSignInRefused(e) && sent.takePasswordsPlace() ->
                getString(Res.string.login_headers_read_by_komga)

            else -> null
        }
    }
}
