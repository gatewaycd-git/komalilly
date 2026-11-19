// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.action.OfflineAction
import java.io.File

actual class BookDeleteFilesAction actual constructor(downloadsDirectory: Flow<PlatformFile>) : OfflineAction {
    private val mutex = Mutex()
    private val downloadRoot = downloadsDirectory

    actual suspend fun execute(file: PlatformFile) {
        mutex.withLock {
            when (val androidFile = file.androidFile) {
                is AndroidFile.FileWrapper -> deleteFile(androidFile.file)
                is AndroidFile.UriWrapper -> deleteSafFile(androidFile.uri)
            }

            val downloadRoot = downloadRoot.first().androidFile
            if (downloadRoot is AndroidFile.UriWrapper) {
                doSafDirectoriesCleanup(downloadRoot.uri)
            }
        }
    }

    // can't reliably get parent from book file uri
    // instead do lookup for empty series directories starting from root directory
    // server -> library -> series -> book
    private fun doSafDirectoriesCleanup(rootUri: Uri) {
        val root = DocumentFile.fromTreeUri(FileKit.context, rootUri)
            ?: error("Can't get directory $rootUri")

        for (serverDir in root.listFiles()) {
            for (libraryDir in serverDir.listFiles()) {
                for (seriesDir in libraryDir.listFiles()) {
                    pruneSafSidecars(seriesDir)
                    if (seriesDir.listFiles().isEmpty()) {
                        seriesDir.delete()
                    }
                }

                if (libraryDir.listFiles().isEmpty()) {
                    libraryDir.delete()
                }
            }

            if (serverDir.listFiles().isEmpty()) {
                serverDir.delete()
            }
        }
    }

    /** As [pruneDownloadSidecars], through the picked folder. */
    private fun pruneSafSidecars(seriesDir: DocumentFile) {
        val children = seriesDir.listFiles()
        val meta = children.firstOrNull { it.isDirectory && it.name == ".komalilly" } ?: return
        val names = children.filter { it != meta }.mapNotNull { it.name }.toSet()
        if (names.isEmpty()) {
            meta.delete()
            return
        }
        meta.listFiles()
            .filter { it.isFile && isOrphanSidecar(it.name, names) }
            .forEach { it.delete() }
    }

    private fun deleteFile(file: File) {
        val seriesDir: File? = file.parentFile
        val libraryDir = seriesDir?.parentFile
        val serverDir = libraryDir?.parentFile

        if (file.exists()) {
            file.delete()
        }
        seriesDir?.let { pruneDownloadSidecars(it) }
        seriesDir?.deleteDirectoryIfEmpty()
        libraryDir?.deleteDirectoryIfEmpty()
        serverDir?.deleteDirectoryIfEmpty()
    }

    private fun File.deleteDirectoryIfEmpty() {
        if (this.exists() && this.listFiles()?.isEmpty() == true) {
            this.delete()
        }
    }

    private fun deleteSafFile(uri: Uri) {
        val context = FileKit.context
        val file = DocumentFile.fromTreeUri(context, uri) ?: error("Can't get file $uri")

        if (file.exists()) {
            file.delete()
        }
    }
}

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
