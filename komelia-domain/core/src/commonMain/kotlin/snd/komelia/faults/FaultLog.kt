// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.faults

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import snd.komelia.lockedOn
import snd.komelia.updates.AppVersion
import kotlin.time.Clock
import kotlin.time.Instant

private val logger = KotlinLogging.logger("snd.komelia.faults.FaultLog")

/** A fault no code caught, as Settings > Advanced > Problems shows it. */
@Serializable
data class Fault(
    /** The last time it happened, in milliseconds. */
    val at: Long,
    val appVersion: String,
    /** What the app runs on, such as "Android 15, Pixel 8". */
    val system: String,
    val details: String,
    val outcome: Outcome = Outcome.CLOSED,
    /** How often it happened in a row. */
    val times: Int = 1,
) {
    val time: Instant get() = Instant.fromEpochMilliseconds(at)

    /** What the app did about it. */
    enum class Outcome { WENT_ON, STARTED_AGAIN, CLOSED }
}

/**
 * fork: the last faults no code caught, newest first, in one small file in the app's own folder. Nothing is sent; the
 * user can copy one from the list. It is written while the app may be ending, so at once and not in a coroutine, and
 * nothing that goes wrong with the file gets in the way of what is done about the fault.
 *
 * [file] null (the web app): nothing is kept.
 */
class FaultLog(
    private val file: Path?,
    private val system: String = "",
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true    // an outcome only a later version of the app knows
    }

    fun add(exception: Throwable, outcome: Fault.Outcome): Unit = lockedOn(this) {
        if (file == null) return@lockedOn
        try {
            val fault = Fault(
                at = now(),
                appVersion = AppVersion.current.toString(),
                system = system,
                details = shortened(exception.stackTraceToString()),
                outcome = outcome,
            )
            val before = read(file)
            val last = before.firstOrNull()
            // one that keeps coming back must not push out all the others
            val isTheSame = last != null && last.copy(at = fault.at, outcome = outcome, times = 1) == fault
            val after = if (isTheSame) listOf(fault.copy(times = last.times + 1)) + before.drop(1)
            else listOf(fault) + before
            write(file, after.take(MOST_KEPT))
        } catch (e: Throwable) {
            // Throwable: the fault can be that there is no memory left, and then this fails of it too
            runCatching { logger.warn(e) { "The fault can't be kept in the list" } }
        }
    }

    /** The app was to start again after the last one, but that didn't help any more. */
    fun lastOneClosedIt(): Unit = lockedOn(this) {
        if (file == null) return@lockedOn
        try {
            val faults = read(file)
            val last = faults.firstOrNull() ?: return@lockedOn
            write(file, listOf(last.copy(outcome = Fault.Outcome.CLOSED)) + faults.drop(1))
        } catch (e: Exception) {
            logger.warn(e) { "The last fault can't be changed in the list" }
        }
    }

    fun all(): List<Fault> = lockedOn(this) { file?.let { read(it) }.orEmpty() }

    /** Empties the list; false when the file can't be removed. */
    fun clear(): Boolean = lockedOn(this) { clearNow() }

    private fun clearNow(): Boolean = try {
        file?.let { SystemFileSystem.delete(it, mustExist = false) }
        true
    } catch (e: Exception) {
        logger.warn(e) { "The list of faults can't be emptied" }
        false
    }

    /** A file that can't be read counts as an empty list, and is written anew with the next fault. */
    private fun read(file: Path): List<Fault> = try {
        if (!SystemFileSystem.exists(file)) emptyList()
        else json.decodeFromString<List<Fault>>(SystemFileSystem.source(file).buffered().use { it.readString() })
    } catch (e: Exception) {
        logger.warn(e) { "The list of faults can't be read" }
        emptyList()
    }

    /** Written beside it first: the app can end at any moment, and half a file would lose the whole list. */
    private fun write(file: Path, faults: List<Fault>) {
        val unfinished = Path("$file.new")
        SystemFileSystem.sink(unfinished).buffered().use { it.writeString(json.encodeToString(faults)) }
        SystemFileSystem.atomicMove(unfinished, file)
    }

    companion object {
        const val MOST_KEPT = 20
        private const val KEPT_OF_START = 12_000
        private const val KEPT_OF_END = 8_000

        /** The start says what failed, the end what caused it; what is between them can go. */
        private fun shortened(details: String): String =
            if (details.length <= KEPT_OF_START + KEPT_OF_END) details
            else details.take(KEPT_OF_START) + "\n…\n" + details.takeLast(KEPT_OF_END)
    }
}
