// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import kotlinx.coroutines.runBlocking
import snd.komelia.secrets.AppKeyring
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** On the desktop an API key the user agreed to keep is in the password store, apart from the server's sign-in. */
class KeyringApiKeyTest {
    private class Store : KeyringBackend {
        val kept = mutableMapOf<String, String>()
        override fun getPassword(service: String, account: String): String? =
            kept[account] ?: throw PasswordAccessException("not found")

        override fun setPassword(service: String, account: String, password: String) {
            kept[account] = password
        }

        override fun deletePassword(service: String, account: String) {
            if (kept.remove(account) == null) throw PasswordAccessException("not found")
        }

        override fun close() = Unit
    }

    private val url = "https://comics.example.org/"

    @Test
    fun aKeptKeyIsThereAtTheNextStart() = runBlocking {
        val store = Store()
        KeyringSecretsRepository(AppKeyring(store)).setApiKey(url, "a-made-up-key")
        // the next start: a new keyring on the same store
        assertEquals("a-made-up-key", KeyringSecretsRepository(AppKeyring(store)).getApiKey(url))
    }

    @Test
    fun theKeyAndTheSignInAreKeptApart() = runBlocking {
        val secrets = KeyringSecretsRepository(AppKeyring(Store()))
        secrets.setCookie(url, "SESSION=made-up")
        secrets.setApiKey(url, "a-made-up-key")
        secrets.deleteApiKey(url)
        assertNull(secrets.getApiKey(url))
        assertEquals("SESSION=made-up", secrets.getCookie(url))
    }

    @Test
    fun forgettingAKeyThatWasNeverKeptIsFine() = runBlocking {
        val secrets = KeyringSecretsRepository(AppKeyring(Store()))
        secrets.deleteApiKey(url)
        assertNull(secrets.getApiKey(url))
    }
}
