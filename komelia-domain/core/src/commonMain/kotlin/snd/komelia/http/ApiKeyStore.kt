// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import kotlinx.coroutines.flow.StateFlow

/** The API key of the server shown (fork: each server's own, see [ServerSessions]). */
class ApiKeyStore(
    private val komgaUrl: StateFlow<String>,
    private val sessions: ServerSessions,
) {
    val apiKey: String? get() = sessions.session(komgaUrl.value).apiKey

    suspend fun setApiKey(url: String, apiKey: String) = sessions.load(url).setApiKey(apiKey)
}
