// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.concurrent.Volatile

private val logger = KotlinLogging.logger { }

/**
 * The passwords that opened a protected book (CBR, CBZ or PDF) so far, the last one first: each is tried on the next
 * such book. One that is to be remembered is kept where the sign-ins are ([read] and [write]), which can be nowhere; it
 * and the others last until the app is closed. [forget] takes away what is kept.
 */
class ArchivePasswords(
    private val read: suspend () -> String? = { null },
    private val write: suspend (String) -> Unit = {},
    private val forget: suspend () -> Unit = {},
) {
    private val lock = Mutex()
    private var isLoaded = false

    @Volatile
    var known: List<String> = emptyList()
        private set

    /** Those that are there again at the next start. */
    @Volatile
    var kept: List<String> = emptyList()
        private set

    /** Those that are gone when the app is closed. */
    val forNow: List<String> get() = known - kept.toSet()

    /** Once, before the first look at the libraries. What can't be read is asked for again. */
    suspend fun load() = lock.withLock { loadOnce() }

    /** [keep]: also after the app is closed. One that is kept already stays so. */
    suspend fun remember(password: String, keep: Boolean) = lock.withLock {
        loadOnce()
        known = (listOf(password) + known).distinct().take(MOST)
        if (!keep && password !in kept) return@withLock
        kept = (listOf(password) + kept).distinct().take(MOST)
        try {
            write(Json.encodeToString(kept))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "The password of a book can't be kept for the next start" }
        }
    }

    /** Throws when that can't be written down: they would be back at the next start, and whoever asked must know. */
    suspend fun forgetAll() = lock.withLock {
        // fork (23 Dec): taken away, not an empty list written: a password store that refused to write kept them
        forget()
        known = emptyList()
        kept = emptyList()
        isLoaded = true
    }

    private suspend fun loadOnce() {
        if (isLoaded) return
        try {
            kept = read()?.let { Json.decodeFromString<List<String>>(it) }.orEmpty()
            known = (known + kept).distinct()
            isLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "The passwords of books can't be read" }
        }
    }

    private companion object {
        const val MOST = 50
    }
}
