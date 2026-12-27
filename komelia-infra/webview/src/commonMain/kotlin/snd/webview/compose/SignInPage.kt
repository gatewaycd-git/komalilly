// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Whether [SignInPage] can be shown here. */
expect fun signInPageIsAvailable(): Boolean

/**
 * The page of a sign-in service in front of the server at [address], in a browser of its own: unlike the one for books
 * it goes wherever the service sends it. It starts with [portalCookies] and no others, and leaves none behind.
 */
@Composable
expect fun SignInPage(
    address: String,
    portalCookies: Map<String, Map<String, String>>,
    onEvent: (SignInPageEvent) -> Unit,
    control: SignInPageControl,
    /** Something of the app's is drawn over it: a computer's browser is a window of its own, above all of the app's. */
    isCovered: Boolean,
    modifier: Modifier = Modifier,
)

sealed interface SignInPageEvent {
    /** The page is at [address] now. */
    data class At(val address: String) : SignInPageEvent

    /** A page of the server itself came: maybe past the service, maybe one of the service's own under that address. */
    class AtServer(
        val cookies: Map<String, String>,
        /** The service's own, by its address. */
        val portalCookies: Map<String, Map<String, String>>,
    ) : SignInPageEvent

    /** Nothing to show: it doesn't load, or would send what is typed unencrypted. */
    data object Failed : SignInPageEvent

    /** Its certificate isn't trusted here, so the page wasn't opened. */
    data object CertificateRefused : SignInPageEvent
}

class SignInPageControl {
    internal var goBack: () -> Boolean = { false }

    /** To the page before; false: there is none. */
    fun back(): Boolean = goBack()
}

/** "a=1; b=2", as a browser gives its cookies. */
internal fun cookiesOf(line: String?): Map<String, String> = line.orEmpty().split(';')
    .mapNotNull { cookie ->
        val name = cookie.substringBefore('=', "").trim()
        if (name.isEmpty()) null else name to cookie.substringAfter('=').trim()
    }
    .toMap()
