// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val logger = KotlinLogging.logger { }

/** Encrypts with a key that only this app on this device can use. */
interface SecretBox {
    fun seal(text: String): String

    /** Throws [LostKeyException] when it can never be opened again, anything else when it may work another time. */
    fun open(sealed: String): String
}

class LostKeyException(cause: Throwable? = null) : Exception("The key this was encrypted with is gone", cause)

interface KeyValues {
    val keys: Set<String>
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/**
 * Secrets kept encrypted in [values]. What older versions kept as it was typed is encrypted at the first use. Whatever
 * goes wrong with the key costs a secret at most, never the start of the app: one that can't be encrypted is not
 * written down and lasts until the app is closed, and one that can't be read counts as not there, so it is asked for.
 */
class SealedSecrets(
    private val values: KeyValues,
    private val box: SecretBox,
    private val isSecret: (key: String) -> Boolean,
) {
    private val lock = Mutex()
    private val untilClosed = mutableMapOf<String, String>()
    private var isChecked = false

    suspend fun get(key: String): String? = lock.withLock {
        sealOldOnes()
        untilClosed[key] ?: values.get(key)?.let { open(key, it) }
    }

    suspend fun set(key: String, value: String) = lock.withLock {
        sealOldOnes()
        write(key, value)
    }

    suspend fun remove(key: String) = lock.withLock {
        untilClosed.remove(key)
        values.remove(key)
    }

    private fun write(key: String, value: String) {
        val sealed = sealOrNull(value)
        if (sealed == null) {
            untilClosed[key] = value
            values.remove(key)
        } else {
            untilClosed.remove(key)
            values.put(key, SEALED + sealed)
        }
    }

    private fun sealOrNull(value: String): String? = try {
        box.seal(value)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "A secret can't be encrypted, so it isn't kept" }
        null
    }

    private fun open(key: String, kept: String): String? = try {
        if (kept.startsWith(SEALED)) box.open(kept.removePrefix(SEALED)) else kept
    } catch (e: CancellationException) {
        throw e
    } catch (e: LostKeyException) {
        logger.warn(e) { "A secret can't be read any more, so it will be asked for again" }
        values.remove(key)
        null
    } catch (e: Exception) {
        logger.warn(e) { "A secret can't be read now" }
        null
    }

    private fun sealOldOnes() {
        if (isChecked) return
        isChecked = true
        for (key in values.keys.filter(isSecret)) {
            val kept = values.get(key)
            if (kept != null && !kept.startsWith(SEALED)) write(key, kept)
        }
    }

    private companion object {
        const val SEALED = "sealed1:"
    }
}
