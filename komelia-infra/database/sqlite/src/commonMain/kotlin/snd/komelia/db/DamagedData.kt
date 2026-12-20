// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.oshai.kotlinlogging.KotlinLogging
import org.jetbrains.exposed.v1.jdbc.Database
import snd.komelia.isDamagedData
import java.io.File

private val logger = KotlinLogging.logger {}

/**
 * fork (19 Dec, integration-test review): the app's databases, each one file in the app's data folder. One that is
 * damaged stops the app at start ([DamagedDatabaseException]) until it is repaired ([DatabaseRepair]).
 */
enum class StoredData(val fileName: String) {
    /** Settings, reader settings, fonts, Find details' copies. */
    APP("komelia.sqlite"),

    /** Servers, downloads, local libraries, reading progress, the app's log. */
    OFFLINE("offline.sqlite"),

    /** Books opened from other apps, and the places in them. */
    OPENED_FILES("opened-files.sqlite"),
}

/**
 * One of the app's databases can't be used: damaged when opened, or found damaged while the app was in use
 * ([noticedWhileRunning]: it opens, but parts of it can't be read). The app shows what happened and offers to repair
 * it.
 */
class DamagedDatabaseException(
    val data: StoredData,
    val file: File,
    val noticedWhileRunning: Boolean,
    cause: Throwable? = null,
) : Exception(
    "${data.fileName} is damaged" + if (noticedWhileRunning) " (found while the app was in use)" else "",
    cause,
)

/** The damaged database a failed start was stopped by, wherever it is in the chain of causes. */
fun damagedDatabaseIn(e: Throwable): DamagedDatabaseException? =
    generateSequence(e) { it.cause }.take(MAX_CAUSES).filterIsInstance<DamagedDatabaseException>().firstOrNull()

private const val MAX_CAUSES = 10

/**
 * The note left beside a database found damaged while the app was in use: at the next start the app offers to repair
 * it before opening it. Damage of that kind shows in some lookups only, so the database itself would open.
 */
internal object DamageNotes {
    fun noteFor(file: File) = File(file.path + "-damaged")

    fun isNoted(file: File) = noteFor(file).exists()

    fun clear(file: File) {
        val note = noteFor(file)
        if (note.exists() && !note.delete()) logger.warn { "the note of damage $note couldn't be deleted" }
    }

    /** Which file each of the app's databases is (weakly kept: a test's database goes when it is dropped). */
    private val files = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Database, File>())

    fun register(database: Database, file: File) {
        files[database] = file
    }

    /** Called with every failed transaction: notes the database when the error says it is damaged. */
    fun noticed(database: Database, error: Throwable) {
        if (!isDamagedData(error)) return
        val file = files[database] ?: return
        // never in the way of the error itself, which the caller passes on
        runCatching {
            if (noteFor(file).createNewFile()) {
                logger.error(error) { "database $file found damaged; the next start offers to repair it" }
            }
        }.onFailure { logger.warn(it) { "damage noticed but couldn't be noted" } }
    }
}
