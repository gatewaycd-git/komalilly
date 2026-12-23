// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.local.KeptFolders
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
            when (val androidFile = file.androidFile) {
                is AndroidFile.FileWrapper -> deleteFile(androidFile.file)
                is AndroidFile.UriWrapper -> {
                    deleteSafFile(androidFile.uri)
                    pruneSafFolders(androidFile.uri)
                }
            }
        }
    }

    /**
     * fork (6 Dec): after a book is deleted through the picked folder, its own series, library and server folders go
     * when nothing is left in them, as with plain files ([deleteFile]). Upstream walked the whole download folder
     * instead, and every entry in it as if it were a folder: "listing" a file gives nothing, so any loose file of the
     * user's there (or in a server's or library's folder) was deleted as "empty", and so was any empty folder of
     * theirs.
     * Files and folders are the user's; only the app's metadata files (.komalilly) are its own.
     *
     * The folders above the book are read from its document id ("primary:Comics/Server/Library/Series/Book.cbz"),
     * never above the picked folder. Where the storage's ids aren't paths, nothing is pruned: empty folders stay.
     * A folder goes only when proven empty ([childNames]): DocumentFile.listFiles() answers "nothing" when listing
     * fails, and a delete through the picked folder takes a folder with everything in it.
     */
    private fun pruneSafFolders(bookUri: Uri) {
        val ids = runCatching {
            DocumentsContract.getTreeDocumentId(bookUri) to DocumentsContract.getDocumentId(bookUri)
        }.getOrNull() ?: return
        val (treeId, bookId) = ids
        val tree = DocumentsContract.buildTreeDocumentUri(bookUri.authority, treeId)
        var id = bookId
        // series, library, server
        repeat(3) { level ->
            id = id.substringBeforeLast('/', "")
            if (!isStrictlyInside(id, treeId)) return
            val name = id.substringAfterLast('/').substringAfterLast(':')
            // a removed server's kept downloads ("<name> (kept)") are a local library: never touched from here
            if (KeptFolders.isKept(name)) return
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            val folder = DocumentFile.fromTreeUri(FileKit.context, uri) ?: return
            if (level == 0) pruneSafSidecars(folder) else pruneSafFolderMarker(folder)
            if (!folder.deleteIfProvenEmpty()) return
        }
        // the download folder itself stays; only its folder file goes once no server's folder is left in it
        val parent = id.substringBeforeLast('/', "")
        if (parent == treeId || isStrictlyInside(parent, treeId)) {
            DocumentFile.fromTreeUri(FileKit.context, DocumentsContract.buildDocumentUriUsingTree(tree, parent))
                ?.let { pruneSafFolderMarker(it) }
        }
    }

    /**
     * As [pruneFolderMarker], through the picked folder: only the app's own folder files go, one by one, and their
     * .komalilly folder only once proven empty; nothing happens unless that folder is all [dir] holds.
     */
    private fun pruneSafFolderMarker(dir: DocumentFile) {
        if (childNames(dir) != setOf(".komalilly")) return
        val meta = dir.findFile(".komalilly")?.takeIf { it.isDirectory } ?: return
        val names = childNames(meta) ?: return
        if (!FOLDER_MARKER_FILES.containsAll(names)) return
        meta.listFiles().filter { it.isFile && it.name in FOLDER_MARKER_FILES }.forEach { it.delete() }
        meta.deleteIfProvenEmpty()
    }

    /** Whether document id [id] is below the picked folder's [treeId] (storage ids are "volume:path/inside"). */
    private fun isStrictlyInside(id: String, treeId: String): Boolean =
        id.isNotEmpty() && id != treeId && id.startsWith(if (treeId.endsWith(":")) treeId else "$treeId/")

    /** Deletes this folder when it is proven to have nothing in it; whether it did. */
    private fun DocumentFile.deleteIfProvenEmpty(): Boolean =
        isDirectory && childNames(this)?.isEmpty() == true && delete()

    /** As [pruneDownloadSidecars], through the picked folder; only the app's own .json files are removed. */
    private fun pruneSafSidecars(seriesDir: DocumentFile) {
        val names = childNames(seriesDir) ?: return
        if (".komalilly" !in names) return
        val meta = seriesDir.findFile(".komalilly")?.takeIf { it.isDirectory } ?: return
        val books = names - ".komalilly"
        meta.listFiles()
            .filter { it.isFile && isOwnSidecar(it.name) && (books.isEmpty() || isOrphanSidecar(it.name, books)) }
            .forEach { it.delete() }
        if (books.isEmpty()) meta.deleteIfProvenEmpty()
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
        val downloads = (downloadsDirectory.firstOrNull()?.androidFile as? AndroidFile.FileWrapper)?.file ?: return
        val isInDownloads = LocalFolderGuard.isInside(file.absolutePath, downloads.absolutePath)
        if (isInDownloads && !downloads.isDirectory) throw DownloadNotDeletedException(listOf(file.name), true)
    }

    private suspend fun deleteFile(file: File) {
        val seriesDir: File? = file.parentFile
        val libraryDir = seriesDir?.parentFile
        val serverDir = libraryDir?.parentFile

        deleteOrFail(file)
        seriesDir?.let { pruneDownloadSidecars(it) }
        seriesDir?.deleteDirectoryIfEmpty()
        libraryDir?.let { pruneFolderMarker(it) }
        libraryDir?.deleteDirectoryIfEmpty()
        serverDir?.let { pruneFolderMarker(it) }
        serverDir?.deleteDirectoryIfEmpty()
        // the download folder itself stays; only its file goes once no server's folder is left in it
        serverDir?.parentFile?.let { pruneFolderMarker(it) }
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
            if (!file.delete() && file.exists()) throw DownloadNotDeletedException(listOf(nameOf(uri)))
            return
        }
        // not there, or not to be told: the card is out, or the folder may no longer be used
        val picked = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
        if (DocumentFile.fromTreeUri(context, picked)?.exists() != true)
            throw DownloadNotDeletedException(listOf(nameOf(uri)), isOutOfReach = true)
    }

    /** The file's name, from its document id: "primary:Comics/Server/Library/Series/Book.cbz". */
    private fun nameOf(uri: Uri): String =
        runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault(uri.toString()).substringAfterLast('/')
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

/** The app's own metadata file name: a book's "<file>.json" or "series.json". */
private fun isOwnSidecar(name: String?): Boolean = name != null && name.endsWith(".json")

/**
 * fork (6 Dec): the names in a picked-folder [dir], or null when they can't be read. Unlike DocumentFile.listFiles(),
 * a failed listing is never mistaken for an empty folder.
 */
private fun childNames(dir: DocumentFile): Set<String>? = runCatching {
    val uri = dir.uri
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri))
    FileKit.context.contentResolver.query(
        children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null,
    )?.use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0) ?: "") }
    }
}.getOrNull()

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
