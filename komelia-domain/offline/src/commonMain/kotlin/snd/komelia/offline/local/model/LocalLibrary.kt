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
