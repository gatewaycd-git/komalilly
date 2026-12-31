// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.http.ApiKeyStore
import snd.komelia.offline.isSignInPageInFront
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.webview.compose.SignInPageEvent
import snd.webview.compose.signInPageIsAvailable

/** The page of a sign-in service in front of the server: when it is shown, and whether it let the app through. */
class LoginPage(
    private val apiKeyStore: ApiKeyStore,
    private val isAvailable: () -> Boolean = ::signInPageIsAvailable,
) {
    class Shown(val address: String, val portalCookies: Map<String, Map<String, String>>)

    val shown = MutableStateFlow<Shown?>(null)

    /** The last sign-in stopped at such a page: the form offers to open it (again). */
    val offered = MutableStateFlow(false)

    /** A page of the server came: it is being asked whether that is past the service. */
    val checking = MutableStateFlow(false)
    private val oneAtATime = Mutex()
    private var passed = false

    /** A sign-in failed with [e]: the page opens by itself, but not a second time after it let the app through. */
    suspend fun signInFailed(e: Throwable, address: String, withToken: Boolean) {
        offered.value = isSignInPageInFront(e) && !withToken && isAvailable()
        if (offered.value && !passed) open(address)
        passed = false
    }

    /** Signing in again to it: Komga's own sign-in may still be good once its service lets the app through. */
    private var again: OfflineMediaServer? = null

    /**
     * Signing in again to [server]: when its sign-in service is what is in the way, straight to its page, unless a
     * token is used instead. Returns what is in the way then.
     */
    suspend fun openIfInTheWay(server: OfflineMediaServer, withToken: Boolean): Exception? {
        val e = apiKeyStore.whatIsInTheWay(server.url)?.takeIf(::isSignInPageInFront) ?: return null
        again = server
        signInFailed(e, server.url, withToken)
        return e
    }

    /** The server signed in to again, if passing its service was all it took. */
    suspend fun signedInAgain(): OfflineMediaServer? {
        val server = again?.takeIf { apiKeyStore.whatIsInTheWay(it.url) == null } ?: return null
        apiKeyStore.keepFront(server.url)
        return server
    }

    suspend fun open(address: String) {
        shown.value = Shown(address, apiKeyStore.portalCookies(address))
    }

    fun close() {
        shown.value = null
    }

    /** Returns whether the app is past the service now; the page is closed then. */
    suspend fun atServer(event: SignInPageEvent.AtServer): Boolean = oneAtATime.withLock {
        val address = shown.value?.address ?: return false
        checking.value = true
        try {
            passed = apiKeyStore.passFront(address, event.cookies, event.portalCookies)
            // closed by the user while it was asked: they don't want it any more
            val wanted = shown.value != null
            if (passed) close()
            return passed && wanted
        } finally {
            checking.value = false
        }
    }
}
