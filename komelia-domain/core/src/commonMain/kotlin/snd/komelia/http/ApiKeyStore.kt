// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import snd.komelia.heartbeat.isSignInRefused

/** The API key, and whether sign-ins are kept, of the server shown (fork: each server's own, see [ServerSessions]). */
class ApiKeyStore(
    private val komgaUrl: StateFlow<String>,
    private val sessions: ServerSessions,
    /** Asks the server at this address, never this device, who is signed in; throws when nobody is. */
    private val ask: suspend (url: String) -> Unit = { error("There is no server to ask") },
) {
    val apiKey: String? get() = sessions.session(komgaUrl.value).apiKey

    suspend fun setApiKey(url: String, apiKey: String) = sessions.load(url).setApiKey(apiKey)

    /** fork (19 Dec): as [ServerSession.clearApiKey]. */
    suspend fun clearApiKey(url: String) = sessions.load(url).clearApiKey()

    /** fork (19 Dec): whether [url] is signed in to (or was, and ran out) with an API key kept on this device. */
    suspend fun hasKey(url: String): Boolean =
        // a half-typed address or an unreadable keyring is no key, never an error on the form
        url.isNotBlank() && runCatching { sessions.load(url).apiKey != null }.getOrDefault(false)

    /** The headers of a sign-in service's token that [url] is known to need (kept, or in use). */
    suspend fun frontHeaders(url: String): Map<String, String> =
        if (url.isBlank()) emptyMap()
        else runCatching { sessions.load(url).front?.headers }.getOrNull().orEmpty()

    /**
     * [headers] go along from the next request on, beside a session of the service's page, if there is one. Returns
     * what was used before, for [putFrontBack] when the sign-in doesn't work; when it does, [keepFront] keeps them.
     */
    suspend fun tryFrontHeaders(url: String, headers: Map<String, String>): FrontAccess? {
        val session = sessions.load(url)
        val before = session.front
        val access = (session.front ?: FrontAccess()).copy(headers = headers)
        session.tryFront(access.takeIf { it != FrontAccess() })
        return before
    }

    /** The sign-in service's own cookies kept for [url], by its address: its page may not ask again with them. */
    suspend fun portalCookies(url: String): Map<String, Map<String, String>> =
        sessions.load(url).front?.portalCookies.orEmpty()

    /**
     * Whether the [cookies] a sign-in service's page left lead to Komga at [url]: it answers itself, be it that nobody
     * is signed in. They are used from then on; if not, what was used before is.
     */
    suspend fun passFront(
        url: String,
        cookies: Map<String, String>,
        portalCookies: Map<String, Map<String, String>>,
    ): Boolean {
        val session = sessions.load(url)
        val before = session.front
        session.tryFront((before ?: FrontAccess()).copy(cookies = cookies, portalCookies = portalCookies))
        var past = false
        try {
            ask(url)
            past = true
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            past = isSignInRefused(e) && !isPasswordTakenInFront(e)
        } finally {
            if (!past) withContext(NonCancellable) { session.tryFront(before) }
        }
        return past
    }

    /** What keeps the app from [url] with the sign-in in use; null: nothing, it works. */
    suspend fun whatIsInTheWay(url: String): Exception? = try {
        ask(url)
        null
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        e
    }

    suspend fun putFrontBack(url: String, before: FrontAccess?) = sessions.load(url).tryFront(before)

    /** What is used is kept for the next start, if the sign-in is. */
    suspend fun keepFront(url: String) = sessions.load(url).let { it.setFront(it.front) }

    /** As [ServerSession.keep]. */
    suspend fun keepSignIn(url: String, agreed: Boolean) = sessions.session(url).keep(agreed)
}
