// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import kotlinx.browser.localStorage

private const val API_KEY_KEY = "KomeliaApiKey"

class WasmJsSecretsRepository : SecretsRepository {
    override suspend fun getCookie(url: String): String? {
        return null
    }

    override suspend fun setCookie(url: String, cookie: String) {
    }

    override suspend fun deleteCookie(url: String) {
    }

    override suspend fun getApiKey(url: String): String? {
        return localStorage.getItem(API_KEY_KEY)
    }

    override suspend fun setApiKey(url: String, apiKey: String) {
        return localStorage.setItem(API_KEY_KEY, apiKey)
    }

    override suspend fun deleteApiKey(url: String) {
        return localStorage.removeItem(API_KEY_KEY)
    }

    // fork: nothing on the web app uses named secrets (Find details isn't there)
    override suspend fun getSecret(name: String): String? = null
    override suspend fun setSecret(name: String, value: String) = Unit
    override suspend fun deleteSecret(name: String) = Unit
}
