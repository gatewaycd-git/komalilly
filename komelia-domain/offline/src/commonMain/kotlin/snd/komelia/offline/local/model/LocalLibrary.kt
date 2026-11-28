// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local.model

import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Instant

/**
 * A folder on this device added as a library. The library itself (name, id) is an ordinary row in the offline
 * LIBRARY table under [snd.komelia.offline.local.LocalDevice]; this holds what only local libraries have.
 *
 * [folder] is the folder's location key: an absolute path on desktop, the persisted tree URI on Android. Files read
 * from the library have keys that start with it, which is how [snd.komelia.offline.local.LocalFolderGuard] keeps the
 * app from ever deleting them.
 */
data class LocalLibrary(
    val libraryId: KomgaLibraryId,
    val folder: String,
    val addedDate: Instant,
    val lastScanDate: Instant? = null,
    val status: LocalLibraryStatus = LocalLibraryStatus.READY,
    /** The folder of libraries this one is part of ([LocalLibraryGroup.id]), or null for a folder added on its own. */
    val groupId: String? = null,
    /**
     * Reads only the book files lying in [folder] itself, not its folders: the library a folder of libraries makes
     * of its loose books (its folders are libraries of their own).
     */
    val rootFilesOnly: Boolean = false,
    /**
     * Its colour (ARGB) for a library added on its own, or null: then one of its own is worked out from its id. Its
     * name is the LIBRARY row's. A library in a folder of libraries shows that folder's colour instead.
     */
    val colour: Long? = null,
)

/**
 * A folder added as a folder of libraries: each folder inside it is a [LocalLibrary] (with [LocalLibrary.groupId]),
 * and book files lying in it directly make one more. Scans add a library for a new folder and remove the library of
 * a folder that's gone. [folder] is a location key like [LocalLibrary.folder].
 */
data class LocalLibraryGroup(
    val id: String,
    val folder: String,
    val addedDate: Instant,
    val lastScanDate: Instant? = null,
    val status: LocalLibraryStatus = LocalLibraryStatus.READY,
    /** The name you gave the folder of libraries, or null: then the folder's own name is shown. */
    val name: String? = null,
    /** Its colour (ARGB), or null: then one of its own is worked out from its id. */
    val colour: Long? = null,
)

enum class LocalLibraryStatus {
    READY,
    SCANNING,

    /**
     * The folder can't be read (drive unplugged, access removed): its books stay listed but can't be opened until
     * it's back.
     */
    UNREACHABLE,
}
