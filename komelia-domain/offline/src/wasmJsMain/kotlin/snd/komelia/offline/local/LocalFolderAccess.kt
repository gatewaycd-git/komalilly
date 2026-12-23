// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/** The web app has no offline storage, so no local libraries. */
actual class LocalFolderAccess actual constructor() {
    actual fun keyOf(folder: PlatformFile): String? = null
    actual suspend fun displayName(folderKey: String): String? = null
    actual suspend fun isReachable(folderKey: String): Boolean = false
    /** fork (19 Dec): no leave to lose here: a folder is readable or it isn't. */
    actual suspend fun hasLeave(folderKey: String): Boolean = true

    actual suspend fun isFile(key: String): Boolean = false
    actual suspend fun list(folderKey: String): List<LocalEntry> = emptyList()
    actual fun childFolder(parentKey: String, name: String, create: Boolean): String? = null
    actual fun writeFile(folderKey: String, name: String, bytes: ByteArray): Unit =
        error("Local libraries aren't available in the web app")
    actual fun comparablePath(key: String): String = key
    actual fun release(folderKey: String) = Unit
    actual fun displayPath(key: String): String = key
    actual fun locationKey(file: PlatformFile): String = file.toString()
    actual fun parentOf(key: String): String? = null
    actual fun fileOf(key: String): PlatformFile = error("Local libraries aren't available in the web app")
    actual fun readBytes(key: String): ByteArray = error("Local libraries aren't available in the web app")
    actual fun deleteFile(folderKey: String, name: String) = Unit
    actual suspend fun putBackDownload(key: String): Boolean = false
    actual fun goesWithTheApp(key: String): Boolean = false
    actual fun copyFile(sourceKey: String, folderKey: String, name: String): String =
        error("Local libraries aren't available in the web app")
    actual fun deleteFolder(key: String) = Unit
    actual fun realPath(key: String): String = key
    actual fun renameFolder(key: String, name: String): String =
        error("Local libraries aren't available in the web app")
    actual fun sha256(key: String): String? = null
}
