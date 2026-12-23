// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.local.LocalFolderGuard
import snd.komelia.offline.sync.DownloadNotDeletedException
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

actual class BookDeleteFilesAction actual constructor(
    private val downloadsDirectory: Flow<PlatformFile>,
) : OfflineAction {
    private val mutex = Mutex()

    actual suspend fun execute(file: PlatformFile) {
        mutex.withLock {
            val bookFile = file.file
            val seriesDir: File? = bookFile.parentFile
            val libraryDir = seriesDir?.parentFile
            val serverDir = libraryDir?.parentFile

            deleteOrFail(bookFile)
            seriesDir?.let { pruneDownloadSidecars(it) }
            seriesDir?.deleteDirectoryIfEmpty()
            libraryDir?.let { pruneFolderMarker(it) }
            libraryDir?.deleteDirectoryIfEmpty()
            serverDir?.let { pruneFolderMarker(it) }
            serverDir?.deleteDirectoryIfEmpty()
            // the download folder itself stays; only its file goes once no server's folder is left in it
            serverDir?.parentFile?.let { pruneFolderMarker(it) }
        }
    }

    /**
     * Whether the file is gone. Windows refuses while a program has it open, a virus scanner for a moment only: it is
     * asked again a few times.
     */
    private suspend fun isGoneAfterDelete(file: File): Boolean {
        repeat(DELETE_TRIES) {
            if (file.delete() || !file.exists()) return true
            delay(BETWEEN_TRIES)
        }
        return false
    }

    /** Fails when [file] is still there, or can't be told of because the download folder can't be reached. */
    private suspend fun deleteOrFail(file: File) {
        if (!isGoneAfterDelete(file)) throw DownloadNotDeletedException(listOf(file.name))
        val downloads = downloadsDirectory.firstOrNull()?.file ?: return
        val isInDownloads = LocalFolderGuard.isInside(file.absolutePath, downloads.absolutePath)
        if (isInDownloads && !downloads.isDirectory) throw DownloadNotDeletedException(listOf(file.name), true)
    }

    private fun File.deleteDirectoryIfEmpty() {
        if (this.exists() && this.listFiles()?.isEmpty() == true) {
            this.delete()
        }
    }
}

private const val DELETE_TRIES = 4
private val BETWEEN_TRIES = 250.milliseconds

/**
 * fork: the metadata files next to downloads (.komalilly, see DownloadSidecarWriter) go with their books: a deleted
 * book's file is removed, and the whole folder once the series folder has no books left (so it can be removed too).
 */
internal fun pruneDownloadSidecars(seriesDir: File) {
    val meta = File(seriesDir, ".komalilly")
    if (!meta.isDirectory) return
    val names = seriesDir.listFiles()?.filter { it.name != meta.name }?.map { it.name }?.toSet() ?: return
    meta.listFiles()?.forEach { file ->
        if (names.isEmpty() || (file.isFile && isOrphanSidecar(file.name, names))) file.delete()
    }
    if (names.isEmpty()) meta.delete()
}

/** A book's metadata file whose book (named [name] without ".json") is no longer among [names]. */
private fun isOrphanSidecar(name: String?, names: Set<String>): Boolean =
    name != null && name.endsWith(".json") && name != "series.json" && name.removeSuffix(".json") !in names

/**
 * fork (6 Dec): a library's or server's download folder holding nothing but its own folder file (see FolderMarkers),
 * or the download folder holding only its own, loses that file, so the folder counts as empty and goes like before.
 */
internal fun pruneFolderMarker(dir: File) {
    val meta = File(dir, ".komalilly")
    if (!meta.isDirectory) return
    if (dir.listFiles()?.any { it.name != meta.name } != false) return
    val files = meta.listFiles() ?: return
    if (files.all { it.isFile && it.name in FOLDER_MARKER_FILES }) {
        files.forEach { it.delete() }
        meta.delete()
    }
}

internal val FOLDER_MARKER_FILES = setOf("library.json", "server.json", "downloads.json")
