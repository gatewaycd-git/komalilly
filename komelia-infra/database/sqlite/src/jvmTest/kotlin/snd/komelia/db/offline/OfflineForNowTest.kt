// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Offline by itself ends with the app; offline mode that was chosen stays. */
class OfflineForNowTest {
    private fun restarted(env: OfflineTestEnvironment): OfflineTestEnvironment {
        env.close(keepFiles = true)
        return OfflineTestEnvironment(folder = env.folder, komga = env.komga)
    }

    private fun OfflineTestEnvironment.isOffline() =
        runBlocking { repositories.offlineSettingsRepository.getOfflineMode().first() }

    @Test
    fun offlineByItselfIsForgottenWhenTheAppEnds() {
        val first = OfflineTestEnvironment()
        runBlocking { first.repositories.offlineSettingsRepository.goOfflineForNow() }
        assertTrue(first.isOffline())

        val second = restarted(first)
        assertFalse(second.isOffline())
        second.close()
    }

    @Test
    fun offlineModeChosenIsKept() {
        val first = OfflineTestEnvironment()
        runBlocking { first.repositories.offlineSettingsRepository.putOfflineMode(true) }

        val second = restarted(first)
        assertTrue(second.isOffline())
        second.close()
    }

    @Test
    fun goingOnlineEndsIt() {
        val env = OfflineTestEnvironment()
        runBlocking {
            env.repositories.offlineSettingsRepository.goOfflineForNow()
            env.repositories.offlineSettingsRepository.putOfflineMode(false)
        }
        assertFalse(env.isOffline())
        env.close()
    }

    @Test
    fun plainHttpIsKeptPerServer() {
        val env = OfflineTestEnvironment()
        runBlocking {
            env.offline.savedServers!!.signedIn("http://one.lan", "a@example.org")
            env.offline.savedServers!!.signedIn("http://two.lan", "b@example.org")
            assertEquals(null, env.offline.savedServers!!.findByUrl("http://one.lan")!!.plainHttpAllowed)
            env.offline.savedServers!!.setPlainHttpAllowed("http://one.lan", true)
            env.offline.savedServers!!.setPlainHttpAllowed("http://two.lan", false)
            // signing in again leaves it as it is
            env.offline.savedServers!!.signedIn("http://one.lan", "a@example.org")
        }
        val second = restarted(env)
        runBlocking {
            assertEquals(true, second.offline.savedServers!!.findByUrl("http://one.lan")!!.plainHttpAllowed)
            assertEquals(false, second.offline.savedServers!!.findByUrl("http://two.lan")!!.plainHttpAllowed)
        }
        second.close()
    }
}
