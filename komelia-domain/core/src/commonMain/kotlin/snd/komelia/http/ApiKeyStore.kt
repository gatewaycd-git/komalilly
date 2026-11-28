// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.http.Url
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.settings.SecretsRepository

class ApiKeyStore(
    private val komgaUrl: StateFlow<Url>,
    private val secretsRepository: SecretsRepository,
) {
    var apiKey: String? = null
        private set

    suspend fun loadStoredApiKey() {
        val url = komgaUrl.value
        apiKey = secretsRepository.getApiKey(url.toString())
    }

    /** fork (several servers): the key kept for the server switched to (null: none). */
    suspend fun loadStoredApiKey(url: String) {
        apiKey = secretsRepository.getApiKey(url)
    }

    suspend fun setApiKey(url: String, apiKey: String) {
        secretsRepository.setApiKey(url, apiKey)
        this.apiKey = apiKey
    }

    suspend fun deleteApiKey(url: String) {
        secretsRepository.deleteApiKey(url)
        this.apiKey = null
    }
}