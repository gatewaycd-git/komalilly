// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Without a password store, or with one that refuses, signing in still works until the app is closed. */
class AppKeyringTest {
    private class Store(var refuses: Boolean = false, var breaks: Boolean = false) : KeyringBackend {
        val kept = mutableMapOf<String, String>()
        private fun check() {
            if (refuses) throw PasswordAccessException("locked")
            check(!breaks) { "the bus went away" }
        }

        override fun getPassword(service: String, account: String): String? {
            check()
            return kept[account] ?: throw PasswordAccessException("not found")
        }

        override fun setPassword(service: String, account: String, password: String) {
            check()
            kept[account] = password
        }

        override fun deletePassword(service: String, account: String) {
            check()
            if (kept.remove(account) == null) throw PasswordAccessException("not found")
        }

        override fun close() = check()
    }

    @Test
    fun `no password store`() {
        val keyring = AppKeyring(null)
        assertFalse(keyring.isAvailable)
        assertEquals(null, keyring.getPassword("s", "a"))
        keyring.setPassword("s", "a", "cookie")
        assertEquals("cookie", keyring.getPassword("s", "a"))
        keyring.deletePassword("s", "a")
        assertEquals(null, keyring.getPassword("s", "a"))
        keyring.close()
    }

    @Test
    fun `one that refuses or breaks keeps the sign-in until the app is closed, then stores again`() {
        for (store in listOf(Store(refuses = true), Store(breaks = true))) {
            val keyring = AppKeyring(store)
            keyring.setPassword("s", "a", "cookie")
            assertEquals("cookie", keyring.getPassword("s", "a"))
            store.refuses = false
            store.breaks = false
            keyring.setPassword("s", "a", "newer")
            assertEquals("newer", store.kept["a"])
            assertEquals("newer", keyring.getPassword("s", "a"))
        }
    }

    @Test
    fun `deleting what isn't there is fine`() {
        val keyring = AppKeyring(Store())
        keyring.deletePassword("s", "a")
        keyring.close()
    }
}
