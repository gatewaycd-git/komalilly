// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import kotlinx.coroutines.flow.StateFlow

/** The API key, and whether sign-ins are kept, of the server shown (fork: each server's own, see [ServerSessions]). */
class ApiKeyStore(
    private val komgaUrl: StateFlow<String>,
    private val sessions: ServerSessions,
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

    suspend fun putFrontBack(url: String, before: FrontAccess?) = sessions.load(url).tryFront(before)

    /** What is used is kept for the next start, if the sign-in is. */
    suspend fun keepFront(url: String) = sessions.load(url).let { it.setFront(it.front) }

    /** As [ServerSession.keep]. */
    suspend fun keepSignIn(url: String, agreed: Boolean) = sessions.session(url).keep(agreed)
}
