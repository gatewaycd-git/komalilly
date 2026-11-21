// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import android.content.SharedPreferences
import androidx.core.content.edit

private const val COOKIE_KEY = "cookieKey"

class AndroidSecretsRepository(
    private val preferences: SharedPreferences
) : SecretsRepository {
    override suspend fun getCookie(url: String): String? {
        return preferences.getString(COOKIE_KEY, null)
    }

    override suspend fun setCookie(url: String, cookie: String) {
        preferences.edit { putString(COOKIE_KEY, cookie) }
    }

    override suspend fun deleteCookie(url: String) {
        preferences.edit { remove(COOKIE_KEY) }
    }

    override suspend fun getApiKey(url: String): String? {
        return null
    }

    override suspend fun setApiKey(url: String, apiKey: String) {
    }

    override suspend fun deleteApiKey(url: String) {
    }
}