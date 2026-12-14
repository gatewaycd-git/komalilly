// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Before several servers (fork), one sign-in cookie was kept for the whole device under this key. */
private const val LEGACY_COOKIE_KEY = "cookieKey"
private const val COOKIE_PREFIX = "cookie:"
private const val API_KEY_PREFIX = "apiKey:"
private const val SECRET_PREFIX = "secret:"

/**
 * Sign-ins are kept per server address (fork: several servers), as the desktop keyring keeps them, so switching back
 * to a server needs no password. All of them are encrypted (fork), see [SealedSecrets].
 */
class AndroidSecretsRepository(
    preferences: SharedPreferences,
    box: SecretBox = KeystoreBox(),
) : SecretsRepository {
    private val secrets = SealedSecrets(InPreferences(preferences), box, isSecret = { key ->
        key == LEGACY_COOKIE_KEY || listOf(COOKIE_PREFIX, API_KEY_PREFIX, SECRET_PREFIX).any { key.startsWith(it) }
    })

    override suspend fun getCookie(url: String): String? {
        get(COOKIE_PREFIX + url)?.let { return it }
        // The device-wide cookie of an older version belongs to the server signed in to then, which is the one the
        // app asks for first at start-up (the cookie store loads the current server's). It moves to that address.
        val legacy = get(LEGACY_COOKIE_KEY) ?: return null
        set(COOKIE_PREFIX + url, legacy)
        remove(LEGACY_COOKIE_KEY)
        return legacy
    }

    override suspend fun setCookie(url: String, cookie: String) = set(COOKIE_PREFIX + url, cookie)

    override suspend fun deleteCookie(url: String) {
        remove(COOKIE_PREFIX + url)
        remove(LEGACY_COOKIE_KEY)
    }

    override suspend fun getApiKey(url: String): String? = get(API_KEY_PREFIX + url)
    override suspend fun setApiKey(url: String, apiKey: String) = set(API_KEY_PREFIX + url, apiKey)
    override suspend fun deleteApiKey(url: String) = remove(API_KEY_PREFIX + url)

    override suspend fun getSecret(name: String): String? = get(SECRET_PREFIX + name)
    override suspend fun setSecret(name: String, value: String) = set(SECRET_PREFIX + name, value)
    override suspend fun deleteSecret(name: String) = remove(SECRET_PREFIX + name)

    // the Keystore is another process, and can take its time
    private suspend fun get(key: String) = withContext(Dispatchers.IO) { secrets.get(key) }
    private suspend fun set(key: String, value: String) = withContext(Dispatchers.IO) { secrets.set(key, value) }
    private suspend fun remove(key: String) = withContext(Dispatchers.IO) { secrets.remove(key) }
}

private class InPreferences(private val preferences: SharedPreferences) : KeyValues {
    override val keys: Set<String> get() = preferences.all.filterValues { it is String }.keys
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun put(key: String, value: String) = preferences.edit { putString(key, value) }
    override fun remove(key: String) = preferences.edit { remove(key) }
}
