// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/**
 * One file or folder found in a local library. [key] is its location key (absolute path on desktop, a document URI
 * inside the picked tree on Android), the same kind of key [LocalFolderGuard] checks.
 */
data class LocalEntry(
    val key: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    /** Last modified, epoch milliseconds; 0 when the platform doesn't say. */
    val lastModified: Long,
)

/**
 * Reads local library folders in place. Desktop uses plain files; Android goes through the folder the user picked
 * (Storage Access Framework), listing a folder with one query instead of one per file.
 */
expect class LocalFolderAccess() {
    /** The key to store for a folder the user picked, or null if the app can't use it. */
    fun keyOf(folder: PlatformFile): String?

    /** The folder's own name, used as the suggested library name. */
    suspend fun displayName(folderKey: String): String?

    /** Whether the folder is there and the app may still read it (drive plugged in, access not removed). */
    suspend fun isReachable(folderKey: String): Boolean

    /** The folder's direct children, files and folders, unsorted. */
    suspend fun list(folderKey: String): List<LocalEntry>

    /** The location key of any file or folder, the same form [list] gives. */
    fun locationKey(file: PlatformFile): String

    /** A file the book readers and extractors can open. */
    fun fileOf(key: String): PlatformFile

    /** Blocking: call it off the main thread. Page reads use it from the readers' IO threads. */
    fun readBytes(key: String): ByteArray
}
