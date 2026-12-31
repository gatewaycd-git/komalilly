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

    /** Windows keeps little under one name: the session of a sign-in service in front of a server is longer. */
    @Test
    fun aLongSecretComesBackWholeAndGoesWhole() = runBlocking {
        val store = Store()
        val long = (1..3500).joinToString("") { ('a' + it % 26).toString() }
        KeyringSecretsRepository(AppKeyring(store)).setSecret("front:$url", long)

        assertEquals(true, store.kept.values.all { it.length <= 1000 }, "${store.kept.values.map { it.length }}")
        val next = KeyringSecretsRepository(AppKeyring(store))
        assertEquals(long, next.getSecret("front:$url"))
        // a shorter one after it leaves nothing of the long one behind
        next.setSecret("front:$url", "short")
        assertEquals("short", next.getSecret("front:$url"))
        assertEquals(1, store.kept.size)

        next.setSecret("front:$url", long)
        next.deleteSecret("front:$url")
        assertNull(next.getSecret("front:$url"))
        assertEquals(emptyMap(), store.kept)
    }

    @Test
    fun aLongSecretWithAPieceMissingIsNone() = runBlocking {
        val store = Store()
        val secrets = KeyringSecretsRepository(AppKeyring(store))
        secrets.setSecret("front:$url", "x".repeat(2500))
        store.kept.remove("secret:front:$url#2")
        assertNull(secrets.getSecret("front:$url"))
    }
}
