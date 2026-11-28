// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** Before several servers (fork), one sign-in cookie was kept for the whole device under this key. */
private const val LEGACY_COOKIE_KEY = "cookieKey"
private const val COOKIE_PREFIX = "cookie:"
private const val API_KEY_PREFIX = "apiKey:"

/**
 * Sign-ins are kept per server address (fork: several servers), as the desktop keyring keeps them, so switching back
 * to a server needs no password.
 */
class AndroidSecretsRepository(
    private val preferences: SharedPreferences
) : SecretsRepository {
    override suspend fun getCookie(url: String): String? {
        preferences.getString(COOKIE_PREFIX + url, null)?.let { return it }
        // The device-wide cookie of an older version belongs to the server signed in to then, which is the one the
        // app asks for first at start-up (the cookie store loads the current server's). It moves to that address.
        val legacy = preferences.getString(LEGACY_COOKIE_KEY, null) ?: return null
        preferences.edit {
            putString(COOKIE_PREFIX + url, legacy)
            remove(LEGACY_COOKIE_KEY)
        }
        return legacy
    }

    override suspend fun setCookie(url: String, cookie: String) {
        preferences.edit { putString(COOKIE_PREFIX + url, cookie) }
    }

    override suspend fun deleteCookie(url: String) {
        preferences.edit {
            remove(COOKIE_PREFIX + url)
            remove(LEGACY_COOKIE_KEY)
        }
    }

    override suspend fun getApiKey(url: String): String? = preferences.getString(API_KEY_PREFIX + url, null)

    override suspend fun setApiKey(url: String, apiKey: String) {
        preferences.edit { putString(API_KEY_PREFIX + url, apiKey) }
    }

    override suspend fun deleteApiKey(url: String) {
        preferences.edit { remove(API_KEY_PREFIX + url) }
    }

    override suspend fun getSecret(name: String): String? = preferences.getString(SECRET_PREFIX + name, null)

    override suspend fun setSecret(name: String, value: String) {
        preferences.edit { putString(SECRET_PREFIX + name, value) }
    }

    override suspend fun deleteSecret(name: String) {
        preferences.edit { remove(SECRET_PREFIX + name) }
    }
}

private const val SECRET_PREFIX = "secret:"
