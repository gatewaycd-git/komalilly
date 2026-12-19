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

    /** As [ServerSession.keep]. */
    suspend fun keepSignIn(url: String, agreed: Boolean) = sessions.session(url).keep(agreed)
}
