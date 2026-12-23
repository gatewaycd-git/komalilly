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

    /**
     * fork (19 Dec): whether the system still lets the app read [folderKey]: on Android, whether the picked folder it
     * is in is still among the app's granted folders (gone after a restore onto a new phone, say). True for a folder
     * that needs no leave (desktop, the app's own storage). A folder can have leave and still be missing.
     */
    suspend fun hasLeave(folderKey: String): Boolean

    /** fork (12 Dec): whether the file [key] is there and the app may still read it. */
    suspend fun isFile(key: String): Boolean

    /** The folder's direct children, files and folders, unsorted. */
    suspend fun list(folderKey: String): List<LocalEntry>

    /**
     * A plain path for comparing folders (is one inside another?). On Android two picked folders have unrelated
     * URIs even when one contains the other; this gives "storage:path/inside" for both.
     */
    fun comparablePath(key: String): String

    /** Where a folder is, for people: "Internal storage › Books › Comics" on Android, the path on desktop. */
    fun displayPath(key: String): String

    /** Gives up the app's access to a folder the user picked (when its library is removed). */
    fun release(folderKey: String)

    /** The location key of any file or folder, the same form [list] gives. */
    fun locationKey(file: PlatformFile): String

    /**
     * The key of the folder holding the file or folder [key], or null when it can't be told (a document provider
     * whose ids aren't paths). Used to find a downloaded book's series folder.
     */
    fun parentOf(key: String): String?

    /** A file the book readers and extractors can open. */
    fun fileOf(key: String): PlatformFile

    /**
     * The key of the folder [name] inside [parentKey], creating it when [create] is set; null when it isn't there.
     * Only used for the metadata folder (.komalilly). Blocking: call it off the main thread.
     */
    fun childFolder(parentKey: String, name: String, create: Boolean): String?

    /**
     * Writes [bytes] as [name] in [folderKey], replacing an existing file: written to a temporary file first, then
     * swapped in, so a crash or a full disk never leaves a half-written file. Only used for metadata files.
     * Blocking: call it off the main thread.
     */
    fun writeFile(folderKey: String, name: String, bytes: ByteArray)

    /**
     * fork (6 Dec): renames the folder [key] to [name] in the same place; returns its new key. Only used on a removed
     * server's download folder, whose downloads are kept as local libraries. Fails (throws) when the name is taken or
     * the storage refuses. Blocking: call it off the main thread.
     */
    fun renameFolder(key: String, name: String): String

    /**
     * fork (23 Dec): the downloaded book [key] isn't there: when the app was ended while a new copy took its place, the
     * old one is still beside it under another name, and gets its own back. Whether it did.
     */
    suspend fun putBackDownload(key: String): Boolean

    /**
     * fork (6 Dec): whether [key] is in the app's own storage, which the system deletes with the app (uninstalled, or
     * its storage cleared) and other apps can't reach: on Android, the app's data and its Android/data folder. The
     * default download folder is there; so are a removed server's downloads kept as local libraries.
     */
    fun goesWithTheApp(key: String): Boolean

    /**
     * fork (6 Dec): copies the file [sourceKey] into the folder [folderKey] as [name], streamed (a comic can be
     * hundreds of MB); returns the copy's key. Fails (throws) when it can't be read or written; a partly written copy
     * may be left, for the caller to remove with its folder. Blocking: call it off the main thread.
     */
    fun copyFile(sourceKey: String, folderKey: String, name: String): String

    /**
     * fork (6 Dec): deletes the folder [key] and everything in it. Only used on a kept library's folder after it was
     * moved (the old copy), or on a copy that failed half way. Blocking: call it off the main thread.
     *
     * fork (23 Dec): a link in it (Windows: a junction too) is taken away itself; what it leads to is never touched.
     */
    fun deleteFolder(key: String)

    /**
     * fork (23 Dec): where the folder [key] really is, links followed; its own place when that can't be told. For
     * noticing a link that leads back to a folder it is in. Blocking: call it off the main thread.
     */
    fun realPath(key: String): String

    /** Blocking: call it off the main thread. Page reads use it from the readers' IO threads. */
    fun readBytes(key: String): ByteArray

    /**
     * Removes the file [name] from [folderKey] if it's there. Only used for metadata files (.komalilly). Blocking:
     * call it off the main thread.
     */
    fun deleteFile(folderKey: String, name: String)

    /**
     * The SHA-256 of the file [key] as lowercase hex, read in small pieces (a book can be gigabytes), or null when
     * [key] isn't a file (a folder of images). Blocking, and slow for big files: call it off the main thread.
     */
    fun sha256(key: String): String?
}
