// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

/**
 * fork (19 Dec): this device's storage is full, in the words each system says it with: Linux and Android ("No space
 * left on device", ENOSPC), Windows ("There is not enough space on the disk") and SQLite ("database or disk is full").
 */
fun isDeviceFull(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(MAX_CAUSES).any { cause -> cause.message?.let(::isDeviceFullText) == true }

/** [isDeviceFull] for an error kept only as its text. */
fun isDeviceFullText(text: String): Boolean = DEVICE_FULL.any { it in text }

private val DEVICE_FULL = listOf(
    "No space left on device", "ENOSPC", "not enough space on the disk", "database or disk is full", "SQLITE_FULL",
)
private const val MAX_CAUSES = 10
