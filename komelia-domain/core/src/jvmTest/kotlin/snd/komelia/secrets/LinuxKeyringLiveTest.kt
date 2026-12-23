// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import de.swiesend.secretservice.functional.Collection
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * fork (23 Dec): a real Linux password store (GNOME Keyring), which answers that it couldn't where the other systems'
 * stores throw: what is deleted stays deleted, also when the store was locked then, and the user's other passwords stay
 * open. Runs only with KOMALILLY_LIVE_KEYRING given, in a session with an unlocked store that belongs to the test.
 */
class LinuxKeyringLiveTest {
    private val given = (System.getenv("KOMALILLY_LIVE_KEYRING") != null)
        .also { if (!it) println("LinuxKeyringLiveTest: KOMALILLY_LIVE_KEYRING not given, no password store touched") }
    private val forgotten = File.createTempFile("komalilly-forgotten", ".json").apply { delete() }

    private fun keyring() = AppKeyring(LinuxSecretService(), forgotten)

    @Test
    fun `stored, read and deleted`() {
        if (!given) return
        val keyring = keyring()
        keyring.setPassword("komalilly-test", "a", "secret")
        assertEquals("secret", LinuxSecretService().getPassword("komalilly-test", "a"))
        keyring.setPassword("komalilly-test", "a", "newer")
        assertEquals("newer", LinuxSecretService().getPassword("komalilly-test", "a"))
        keyring.deletePassword("komalilly-test", "a")
        assertEquals(null, LinuxSecretService().getPassword("komalilly-test", "a"))
        keyring.deletePassword("komalilly-test", "never there")
        assertFalse(forgotten.exists(), "a store that works leaves nothing to note")
        assertEquals(null, LinuxSecretService().getPassword("komalilly-test", "works"))
        assertFalse(Collection.openDefault().get().isLocked, "the user's other passwords stay open")
    }

    /** Nobody answers the store's question for its password here, as when it is closed or left alone. */
    @Test
    fun `deleted while it is locked`() {
        if (!given) return
        keyring().setPassword("komalilly-test", "b", "secret")
        assertTrue(Collection.openDefault().get().lock(), "locked")

        keyring().deletePassword("komalilly-test", "b")

        assertTrue(forgotten.exists(), "noted, as the store refused")
        assertEquals(null, keyring().getPassword("komalilly-test", "b"), "not used again")
    }
}
