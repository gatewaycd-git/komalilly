// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    /** Forgotten while the store refused, it came back at the next start (23 Dec). */
    @Test
    fun `deleted while the store refuses, it stays gone, and is deleted once the store allows it`() {
        val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { delete() }
        for (breaks in listOf(false, true)) {
            val store = Store()
            AppKeyring(store, forgotten).setPassword("s", "a", "secret")
            store.refuses = !breaks
            store.breaks = breaks
            AppKeyring(store, forgotten).deletePassword("s", "a")
            assertEquals("secret", store.kept["a"], "the store refused")
            assertFalse("secret" in forgotten.readText(), "only which one is noted")

            // the next start, the store still refusing; then one with it working again
            assertEquals(null, AppKeyring(store, forgotten).getPassword("s", "a"))
            store.refuses = false
            store.breaks = false
            val later = AppKeyring(store, forgotten)
            assertEquals(null, later.getPassword("s", "a"))
            assertEquals(emptyMap(), store.kept)
            assertFalse(forgotten.exists(), "nothing left to forget")
        }
    }

    @Test
    fun `a password stored again after it was forgotten is there again`() {
        val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { delete() }
        val store = Store().apply { kept["a"] = "old" }
        store.refuses = true
        val keyring = AppKeyring(store, forgotten)
        keyring.deletePassword("s", "a")
        keyring.setPassword("s", "a", "newer") // refused too: until the app is closed
        assertEquals("newer", keyring.getPassword("s", "a"))
        store.refuses = false
        keyring.setPassword("s", "a", "newest")
        assertEquals("newest", AppKeyring(store, forgotten).getPassword("s", "a"))
        assertFalse(forgotten.exists())
    }

    @Test
    fun `deleting what a working store doesn't have is not noted, and leaves nothing in it`() {
        val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { delete() }
        val store = Store()
        AppKeyring(store, forgotten).deletePassword("s", "a")
        assertFalse(forgotten.exists())
        assertEquals(emptyMap(), store.kept)
    }

    @Test
    fun `neither deleted nor noted is said`() {
        val noFolder = File(File.createTempFile("komalilly-forgotten", ".txt"), "in a file.json")
        val keyring = AppKeyring(Store(refuses = true), noFolder)
        val said = assertFailsWith<PasswordNotDeletedException> { keyring.deletePassword("s", "a") }
        assertEquals(ErrorKind.OWN_WORDS, errorKind(said), "its words are for whoever reads them")
        assertEquals(null, keyring.getPassword("s", "a"))
    }

    @Test
    fun `a list of forgotten passwords that can't be read keeps nothing from working`() {
        val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { writeText("[[\"half") }
        val keyring = AppKeyring(Store(), forgotten)
        keyring.setPassword("s", "a", "cookie")
        assertEquals("cookie", keyring.getPassword("s", "a"))
    }

    /** Linux: a locked store asks the user for its password at every try, so a start tries once, not once for each. */
    @Test
    fun aStoreThatStaysLockedIsAskedOnceAtTheStart() {
        val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { delete() }
        val locked = LockedStore()
        AppKeyring(locked, forgotten).run {
            deletePassword("s", "a")
            deletePassword("s", "b")
        }
        assertEquals(2, locked.asked, "once for each that was to be deleted")

        val later = AppKeyring(locked, forgotten)

        assertEquals(3, locked.asked)
        assertEquals(null, later.getPassword("s", "a"), "not used, though it is still there")
        assertEquals(null, later.getPassword("s", "b"))
        forgotten.delete()
    }

    private class LockedStore : KeyringBackend, KnowsWhatIsStored {
        var asked = 0

        override fun getPassword(service: String, account: String): String? = refuse()
        override fun setPassword(service: String, account: String, password: String) = refuse()
        override fun deletePassword(service: String, account: String) = refuse()
        override fun close() = Unit

        private fun refuse(): Nothing {
            asked++
            throw PasswordAccessException("locked")
        }
    }
}
