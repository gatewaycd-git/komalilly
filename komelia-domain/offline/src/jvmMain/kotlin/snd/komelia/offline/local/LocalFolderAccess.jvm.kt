// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.offline.sync.DownloadFilesIn
import snd.komelia.offline.sync.downloadPlacingMutex
import snd.komelia.offline.sync.putBackLeftAside
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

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

    /** fork (19 Dec): no leave to lose here: a folder is readable or it isn't. */
    actual suspend fun hasLeave(folderKey: String): Boolean = true

    actual suspend fun isFile(key: String): Boolean = withContext(Dispatchers.IO) { File(key).isFile }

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
        // fork (19 Dec): a disk that fills up halfway leaves a part of it: removed, so nothing half-written stays
        // beside the books (the file it was to replace is untouched)
        try {
            temp.writeBytes(bytes)
        } catch (e: IOException) {
            temp.delete()
            throw e
        }
        // Windows refuses to replace a file someone has open for that moment (the app reading it, a virus scan, the
        // search indexer): try again for a little while before giving up, and leave no half-written copy behind
        var tries = 0
        while (true) {
            try {
                moveInPlace(temp, target)
                return
            } catch (e: FileSystemException) {
                if (++tries >= REPLACE_TRIES) {
                    temp.delete()
                    throw e
                }
                Thread.sleep(REPLACE_WAIT_MS * tries)
            }
        }
    }

    private fun moveInPlace(temp: File, target: File) {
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

    /** A desktop app's folders stay when it's uninstalled. */
    actual fun goesWithTheApp(key: String): Boolean = false

    actual fun copyFile(sourceKey: String, folderKey: String, name: String): String {
        val target = File(folderKey, name)
        File(sourceKey).inputStream().use { source -> target.outputStream().use { source.copyTo(it) } }
        return target.absoluteFile.normalize().path
    }

    actual fun deleteFolder(key: String) {
        val folder = File(key)
        if (folder.exists()) deleteButNotThroughLinks(folder)
    }

    actual fun realPath(key: String): String =
        try {
            File(key).toPath().toRealPath().toString()
        } catch (_: IOException) {
            comparablePath(key)
        }

    actual fun renameFolder(key: String, name: String): String {
        val folder = File(key).absoluteFile.normalize()
        val target = File(folder.parentFile, name)
        check(folder.isDirectory) { "Not a folder: $folder" }
        check(!target.exists()) { "Already there: $target" }
        check(folder.renameTo(target)) { "Can't rename $folder to $name" }
        return target.path
    }

    actual suspend fun putBackDownload(key: String): Boolean = downloadPlacingMutex.withLock {
        withContext(Dispatchers.IO) {
            val file = File(key).absoluteFile.normalize()
            DownloadFilesIn(file.parentFile).putBackLeftAside(file.name)
        }
    }

    actual fun readBytes(key: String): ByteArray = File(key).readBytes()

    actual fun deleteFile(folderKey: String, name: String) {
        val file = File(folderKey, name)
        if (file.isFile) check(file.delete()) { "Can't delete $file" }
    }

    actual fun sha256(key: String): String? {
        val file = File(key)
        if (!file.isFile) return null
        return file.inputStream().use { sha256Of(it) }
    }
}

/**
 * fork (23 Dec): deletes [file], and a folder with everything in it, without ever going through a link: a link is
 * taken away itself, and what it leads to stays. (Kotlin's deleteRecursively goes through it, and deleted the files
 * there.) Throws at the first thing that can't be deleted, or that can't be told from a link.
 */
private fun deleteButNotThroughLinks(file: File) {
    if (!isLink(file) && file.isDirectory) {
        val children = file.listFiles() ?: throw IOException("Can't read $file")
        children.forEach { deleteButNotThroughLinks(it) }
    }
    if (!file.delete()) throw IOException("Can't delete $file")
}

private fun isLink(file: File): Boolean {
    val path = file.toPath()
    val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    if (attributes.isSymbolicLink) return true
    // Windows has another kind of link, a junction, which Java only calls "other". So are folders that are no link
    // (OneDrive's): a junction is the one that is really somewhere else than where it lies
    if (!attributes.isOther) return false
    val folder = path.toAbsolutePath().parent ?: return false
    return try {
        path.toRealPath() != folder.toRealPath().resolve(path.fileName)
    } catch (_: NoSuchFileException) {
        true // it leads nowhere
    }
}

/** Reads [stream] in 64 KB pieces, so a book of any size needs no more memory than that. */
private fun sha256Of(stream: java.io.InputStream): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
    }
    return digest.digest().joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

/** Replacing a file Windows has busy: tries, and the wait after the first (longer each time, 0.75 s in all). */
private const val REPLACE_TRIES = 6
private const val REPLACE_WAIT_MS = 50L
