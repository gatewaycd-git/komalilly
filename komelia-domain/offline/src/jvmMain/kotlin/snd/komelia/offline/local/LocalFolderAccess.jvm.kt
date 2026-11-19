// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

actual class LocalFolderAccess actual constructor() {

    actual fun keyOf(folder: PlatformFile): String? {
        val file = folder.file.absoluteFile.normalize()
        return if (file.isDirectory) file.path else null
    }

    actual suspend fun displayName(folderKey: String): String? = File(folderKey).name.ifBlank { null }

    actual suspend fun isReachable(folderKey: String): Boolean = withContext(Dispatchers.IO) {
        val folder = File(folderKey)
        folder.isDirectory && folder.canRead()
    }

    actual suspend fun list(folderKey: String): List<LocalEntry> = withContext(Dispatchers.IO) {
        val children = File(folderKey).listFiles() ?: error("Can't read folder $folderKey")
        children.map { file ->
            LocalEntry(
                key = file.absoluteFile.normalize().path,
                name = file.name,
                isDirectory = file.isDirectory,
                size = if (file.isDirectory) 0 else file.length(),
                lastModified = file.lastModified(),
            )
        }
    }

    actual fun childFolder(parentKey: String, name: String, create: Boolean): String? {
        val folder = File(parentKey, name)
        if (create && !folder.exists()) folder.mkdirs()
        return folder.takeIf { it.isDirectory }?.absoluteFile?.normalize()?.path
    }

    actual fun writeFile(folderKey: String, name: String, bytes: ByteArray) {
        val target = File(folderKey, name)
        val temp = File(folderKey, "$name.tmp")
        temp.writeBytes(bytes)
        try {
            Files.move(
                temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    actual fun comparablePath(key: String): String = File(key).absoluteFile.normalize().path

    actual fun release(folderKey: String) = Unit

    actual fun displayPath(key: String): String = comparablePath(key)

    actual fun locationKey(file: PlatformFile): String = file.file.absoluteFile.normalize().path

    actual fun parentOf(key: String): String? = File(key).absoluteFile.normalize().parentFile?.path

    actual fun fileOf(key: String): PlatformFile = PlatformFile(File(key))

    actual fun readBytes(key: String): ByteArray = File(key).readBytes()
}
