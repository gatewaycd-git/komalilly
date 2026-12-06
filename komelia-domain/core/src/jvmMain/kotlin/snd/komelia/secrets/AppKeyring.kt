// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import com.github.javakeyring.internal.KeyringBackendFactory
import com.github.javakeyring.internal.windows.WinCredentialStoreBackend
import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.DesktopPlatform
import snd.komelia.DesktopPlatform.Linux
import snd.komelia.DesktopPlatform.Windows
import java.util.concurrent.ConcurrentHashMap

private val logger = KotlinLogging.logger("snd.komelia.secrets.AppKeyring")

/**
 * The system's password store. fork: without one (Linux without GNOME Keyring or KWallet), or when it refuses, what
 * should be kept there lasts until the app is closed.
 */
class AppKeyring(private val backend: KeyringBackend? = systemBackend()) {
    private val untilClosed = ConcurrentHashMap<Pair<String, String>, String>()

    /** There is a password store; false: nothing is kept after the app is closed. */
    val isAvailable: Boolean get() = backend != null

    fun getPassword(service: String, account: String): String? {
        untilClosed[service to account]?.let { return it }
        return try {
            val password: String? = backend?.getPassword(service, account)
            password
        } catch (ignored: PasswordAccessException) {
            null
        } catch (e: RuntimeException) {
            logger.warn(e) { "the password store couldn't be read" }
            null
        }
    }

    fun setPassword(service: String, account: String, password: String) {
        val stored = onBackend { it.setPassword(service, account, password) }
        if (stored) untilClosed.remove(service to account)
        else untilClosed[service to account] = password
    }

    fun deletePassword(service: String, account: String) {
        untilClosed.remove(service to account)
        onBackend { it.deletePassword(service, account) }
    }

    fun close() {
        onBackend { it.close() }
    }

    private fun onBackend(action: (KeyringBackend) -> Unit): Boolean {
        if (backend == null) return false
        return try {
            action(backend)
            true
        } catch (e: PasswordAccessException) {
            logger.warn { "the password store refused: ${e.message}" }
            false
        } catch (e: RuntimeException) {
            logger.warn(e) { "the password store failed" }
            false
        }
    }
}

private fun systemBackend(): KeyringBackend? = try {
    when (DesktopPlatform.Current) {
        Linux -> linuxSecretService() ?: KeyringBackendFactory.create()
        Windows -> WinCredentialStoreBackend()
        else -> KeyringBackendFactory.create()
    }
} catch (e: Exception) {
    logger.warn(e) { "there is no password store" }
    null
} catch (e: LinkageError) {
    logger.warn(e) { "the password store's library couldn't be loaded" }
    null
}

private fun linuxSecretService(): KeyringBackend? = try {
    LinuxSecretService()
} catch (e: Exception) {
    logger.warn { "no secret service: ${e.message}" }
    null
}
