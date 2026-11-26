// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import com.github.javakeyring.PasswordAccessException
import snd.komelia.secrets.AppKeyring

private const val KEYRING_SERVICE_NAME = "komelia"

class KeyringSecretsRepository(private val keyring: AppKeyring) : SecretsRepository {

    override suspend fun getCookie(url: String): String? {
        return try {
            keyring.getPassword(KEYRING_SERVICE_NAME, url)
        } catch (ignored: PasswordAccessException) {
            null
        }
    }

    override suspend fun setCookie(url: String, cookie: String) {
        keyring.setPassword(KEYRING_SERVICE_NAME, url, cookie)
    }

    override suspend fun deleteCookie(url: String) {
        keyring.deletePassword(KEYRING_SERVICE_NAME, url)
    }

    override suspend fun getApiKey(url: String): String? {
        return null
    }

    override suspend fun setApiKey(url: String, apiKey: String) {
    }

    override suspend fun deleteApiKey(url: String) {
    }

    override suspend fun getSecret(name: String): String? {
        return try {
            keyring.getPassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name)
        } catch (ignored: PasswordAccessException) {
            null
        }
    }

    override suspend fun setSecret(name: String, value: String) {
        keyring.setPassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name, value)
    }

    override suspend fun deleteSecret(name: String) {
        try {
            keyring.deletePassword(KEYRING_SERVICE_NAME, SECRET_PREFIX + name)
        } catch (ignored: PasswordAccessException) {
            // nothing stored
        }
    }
}

private const val SECRET_PREFIX = "secret:"
