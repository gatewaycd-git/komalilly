// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.secrets

import com.github.javakeyring.PasswordAccessException
import com.github.javakeyring.internal.KeyringBackend
import com.github.javakeyring.internal.KeyringBackendFactory
import com.github.javakeyring.internal.windows.WinCredentialStoreBackend
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.json.Json
import snd.komelia.DesktopPlatform
import snd.komelia.DesktopPlatform.Linux
import snd.komelia.DesktopPlatform.Windows
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

private val logger = KotlinLogging.logger("snd.komelia.secrets.AppKeyring")

/**
 * The system's password store. fork: without one (Linux without GNOME Keyring or KWallet), or when it refuses, what
 * should be kept there lasts until the app is closed.
 *
 * fork (23 Dec): what was to be deleted while the store refused is noted in the file [forgotten] (which password, never
 * the password itself): it is as good as deleted from then on, and is deleted as soon as the store allows it. It came
 * back at the next start.
 */
class AppKeyring(
    private val backend: KeyringBackend? = systemBackend(),
    forgotten: File? = null,
) {
    private val untilClosed = ConcurrentHashMap<Pair<String, String>, String>()
    private val stillStored = ForgottenPasswords(forgotten)

    init {
        // a locked store asks for its password at each try: once is enough, and the rest stays noted
        stillStored.all.all { (service, account) -> tryAgain(service, account) }
    }

    /** There is a password store; false: nothing is kept after the app is closed. */
    val isAvailable: Boolean get() = backend != null

    fun getPassword(service: String, account: String): String? {
        untilClosed[service to account]?.let { return it }
        if (service to account in stillStored.all) return null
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
        if (stored) {
            untilClosed.remove(service to account)
            // the one that was to be deleted is replaced
            noteQuietly { stillStored.remove(service to account) }
        } else untilClosed[service to account] = password
    }

    /** Throws [PasswordNotDeletedException] when it's neither deleted nor noted: it'd be back at the next start. */
    fun deletePassword(service: String, account: String) {
        untilClosed.remove(service to account)
        if (isDeleted(service, account)) {
            noteQuietly { stillStored.remove(service to account) }
            return
        }
        try {
            stillStored.add(service to account)
        } catch (e: IOException) {
            logger.warn(e) { "the password store refused to delete $account, and that couldn't be noted" }
            throw PasswordNotDeletedException()
        }
    }

    private fun tryAgain(service: String, account: String): Boolean = isDeleted(service, account)
        .also { if (it) noteQuietly { stillStored.remove(service to account) } }

    /** Whether the store surely doesn't hold it any more. */
    private fun isDeleted(service: String, account: String): Boolean {
        if (onBackend { it.deletePassword(service, account) }) return true
        if (backend is KnowsWhatIsStored) return false
        // a store says no in the same way when there is nothing to delete: one that works otherwise had nothing
        var isThere = false
        onBackend { store ->
            val stored: String? = store.getPassword(service, account)
            isThere = stored != null
        }
        return !isThere && onBackend {
            it.setPassword(service, WORKS, WORKS)
            it.deletePassword(service, WORKS)
        }
    }

    /** A note too many does no harm: that password is asked for again. */
    private fun noteQuietly(note: () -> Unit) {
        try {
            note()
        } catch (e: IOException) {
            logger.warn(e) { "the list of forgotten passwords couldn't be written" }
        }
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

/** A password store whose deletePassword only throws when the password may still be there, not when there was none. */
interface KnowsWhatIsStored

/** Said as it is to whoever wanted something forgotten. */
class PasswordNotDeletedException : Exception(
    "This computer's password store wouldn't delete it, so it may be back when Komalilly is opened again. " +
        "Try once more."
)

/** Stored and deleted again, to see whether the store works. */
private const val WORKS = "works"

/** Passwords (their service and account) that are to be gone, but may still be in the store; kept in [file]. */
private class ForgottenPasswords(private val file: File?) {
    @Volatile
    var all: Set<Pair<String, String>> = read()
        private set

    @Synchronized
    fun add(password: Pair<String, String>) {
        if (password !in all) save(all + password)
    }

    @Synchronized
    fun remove(password: Pair<String, String>) {
        if (password in all) save(all - password)
    }

    private fun save(passwords: Set<Pair<String, String>>) {
        // forgotten in this session in any case
        all = passwords
        if (file == null) return
        if (passwords.isEmpty()) {
            Files.deleteIfExists(file.toPath())
            return
        }
        // beside it first: a disk that is full must not leave half of the list
        val written = File(file.path + ".tmp")
        written.writeText(Json.encodeToString(passwords.map { listOf(it.first, it.second) }))
        Files.move(written.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun read(): Set<Pair<String, String>> = try {
        if (file == null || !file.exists()) emptySet()
        else Json.decodeFromString<List<List<String>>>(file.readText()).map { it[0] to it[1] }.toSet()
    } catch (e: IOException) {
        logger.warn(e) { "the list of forgotten passwords can't be read" }
        emptySet()
    } catch (e: RuntimeException) {
        logger.warn(e) { "the list of forgotten passwords isn't one" }
        emptySet()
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
