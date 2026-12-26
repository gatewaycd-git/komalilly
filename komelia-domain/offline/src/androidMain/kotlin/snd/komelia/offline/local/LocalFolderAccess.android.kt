// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.offline.sync.DownloadFilesIn
import snd.komelia.offline.sync.SafDownloadFolder
import snd.komelia.offline.sync.downloadPlacingMutex
import snd.komelia.offline.sync.putBackLeftAside
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes

/**
 * Picked folders are tree URIs (content://…/tree/<id>); everything inside is addressed as a document of that tree
 * (content://…/tree/<id>/document/<docId>), which keeps the folder's persisted permission working for its children
 * and keeps their keys inside the folder's key for [LocalFolderGuard]. Plain file paths (app storage) work too.
 */
actual class LocalFolderAccess actual constructor() {
    private val resolver: ContentResolver get() = FileKit.context.contentResolver

    actual fun keyOf(folder: PlatformFile): String? = when (val f = folder.androidFile) {
        is AndroidFile.FileWrapper -> f.file.absoluteFile.normalize().takeIf { it.isDirectory }?.path
        is AndroidFile.UriWrapper -> f.uri.takeIf { isTree(it) }?.toString()
    }

    actual suspend fun displayName(folderKey: String): String? = withContext(Dispatchers.IO) {
        if (!isContent(folderKey)) return@withContext File(folderKey).name.ifBlank { null }
        runCatching {
            resolver.query(documentUri(Uri.parse(folderKey)), NAME, null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    actual suspend fun isReachable(folderKey: String): Boolean = withContext(Dispatchers.IO) {
        if (!isContent(folderKey)) {
            val folder = File(folderKey)
            return@withContext folder.isDirectory && folder.canRead()
        }
        val uri = Uri.parse(folderKey)
        // fork: a library inside a folder of libraries is a document of that folder's tree, which holds the access
        val tree = treeOf(uri)
        val permitted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        permitted && runCatching {
            resolver.query(documentUri(uri), MIME, null, null, null)?.use { c ->
                c.moveToFirst() && c.getString(0) == Document.MIME_TYPE_DIR
            } == true
        }.getOrDefault(false)
    }

    actual suspend fun hasLeave(folderKey: String): Boolean = withContext(Dispatchers.IO) {
        if (!isContent(folderKey)) return@withContext true
        val tree = runCatching { treeOf(Uri.parse(folderKey)) }.getOrNull() ?: return@withContext false
        resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
    }

    actual suspend fun isFile(key: String): Boolean = withContext(Dispatchers.IO) {
        if (!isContent(key)) File(key).isFile
        else runCatching {
            resolver.query(documentUri(Uri.parse(key)), MIME, null, null, null)?.use { c ->
                c.moveToFirst() && c.getString(0) != Document.MIME_TYPE_DIR
            } == true
        }.getOrDefault(false)
    }

    actual suspend fun list(folderKey: String): List<LocalEntry> = withContext(Dispatchers.IO) { listNow(folderKey) }

    actual fun childFolder(parentKey: String, name: String, create: Boolean): String? {
        if (!isContent(parentKey)) {
            val folder = File(parentKey, name)
            if (create && !folder.exists()) folder.mkdirs()
            return folder.takeIf { it.isDirectory }?.absoluteFile?.normalize()?.path
        }
        val existing = listNow(parentKey).firstOrNull { it.isDirectory && it.name == name }?.key
        return existing ?: if (create) {
            val parent = documentUri(Uri.parse(parentKey))
            DocumentsContract.createDocument(resolver, parent, Document.MIME_TYPE_DIR, name)?.toString()
        } else null
    }

    /** Only ever used on the metadata folder's own files (a stale temporary file, the file being replaced). */
    private fun delete(entry: LocalEntry) = DocumentsContract.deleteDocument(resolver, Uri.parse(entry.key))

    /**
     * Through the picked folder there's no atomic replace, so: write a temporary document, delete the old file,
     * rename the temporary one. A crash can at worst leave the temporary file, which the next write cleans up.
     */
    actual fun writeFile(folderKey: String, name: String, bytes: ByteArray) {
        if (!isContent(folderKey)) {
            val target = File(folderKey, name)
            val temp = File(folderKey, "$name.tmp")
            // fork (19 Dec): a disk that fills up halfway leaves a part of it: removed, nothing half-written stays
            try {
                temp.writeBytes(bytes)
            } catch (e: IOException) {
                temp.delete()
                throw e
            }
            if (!temp.renameTo(target)) {
                target.delete()
                check(temp.renameTo(target)) { "Can't replace $target" }
            }
            return
        }
        val tempName = "$name.tmp"
        val children = listNow(folderKey)
        children.filter { it.name == tempName }.forEach { delete(it) }
        val parent = documentUri(Uri.parse(folderKey))
        // a neutral type, so the provider doesn't add an extension to the name
        val temp = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", tempName)
            ?: error("Can't create $tempName")
        try {
            checkNotNull(resolver.openOutputStream(temp, "wt")) { "Can't write $tempName" }.use { it.write(bytes) }
        } catch (e: IOException) {
            // fork (19 Dec): as above, for a folder picked in Android's picker
            runCatching { DocumentsContract.deleteDocument(resolver, temp) }
            throw e
        }
        children.filter { it.name == name }.forEach { delete(it) }
        checkNotNull(DocumentsContract.renameDocument(resolver, temp, name)) { "Can't rename $tempName" }
    }

    actual fun deleteFile(folderKey: String, name: String) {
        if (!isContent(folderKey)) {
            val file = File(folderKey, name)
            if (file.isFile) check(file.delete()) { "Can't delete $file" }
            return
        }
        listNow(folderKey).filter { !it.isDirectory && it.name == name }.forEach { delete(it) }
    }

    actual fun sha256(key: String): String? {
        if (!isContent(key)) {
            val file = File(key)
            return if (file.isFile) file.inputStream().use { sha256Of(it) } else null
        }
        val uri = Uri.parse(key)
        val type = resolver.getType(uri)
        if (type == Document.MIME_TYPE_DIR) return null
        val stream = resolver.openInputStream(uri) ?: error("Can't open $key")
        return stream.use { sha256Of(it) }
    }

    private fun listNow(folderKey: String): List<LocalEntry> {
        if (!isContent(folderKey)) return listFiles(folderKey)
        val uri = Uri.parse(folderKey)
        val tree = treeOf(uri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentIdOf(uri))
        val cursor = resolver.query(children, CHILD_COLUMNS, null, null, null)
            ?: error("Can't read folder $folderKey")
        return cursor.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val isDirectory = c.getString(2) == Document.MIME_TYPE_DIR
                    add(
                        LocalEntry(
                            key = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)).toString(),
                            name = name,
                            isDirectory = isDirectory,
                            size = if (isDirectory || c.isNull(3)) 0 else c.getLong(3),
                            lastModified = if (c.isNull(4)) 0 else c.getLong(4),
                        )
                    )
                }
            }
        }
    }

    actual fun comparablePath(key: String): String {
        if (!isContent(key)) return File(key).absoluteFile.normalize().path
        val uri = Uri.parse(key)
        // external storage document ids are "volume:path/inside"
        return "${uri.authority}/${plainDocumentId(documentIdOf(uri)).replace(':', '/')}"
    }

    actual fun displayPath(key: String): String {
        if (!isContent(key)) return appStoragePath(key) ?: File(key).absolutePath
        val id = plainDocumentId(documentIdOf(Uri.parse(key)))
        val volume = id.substringBefore(':')
        val parts = id.substringAfter(':', "").split('/').filter { it.isNotEmpty() }
        val place = PlaceNames.current.let { if (volume == "primary") it.internalStorage else it.removable }
        return (listOf(place) + parts).joinToString(" › ")
    }

    actual fun release(folderKey: String) {
        if (!isContent(folderKey)) return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(folderKey), flags) }
            .onSuccess { Log.i(TAG, "Gave back access to $folderKey") }
            .onFailure { Log.w(TAG, "Couldn't give back access to $folderKey", it) }
    }

    actual fun locationKey(file: PlatformFile): String = when (val f = file.androidFile) {
        is AndroidFile.FileWrapper -> f.file.absoluteFile.normalize().path
        is AndroidFile.UriWrapper -> f.uri.toString()
    }

    actual fun parentOf(key: String): String? {
        if (!isContent(key)) return File(key).absoluteFile.normalize().parentFile?.path
        // storage document ids are "volume:path/inside": the parent is the id up to the last slash, in the same tree
        val uri = Uri.parse(key)
        val id = documentIdOf(uri)
        return if (!id.contains('/')) null
        else DocumentsContract.buildDocumentUriUsingTree(treeOf(uri), id.substringBeforeLast('/')).toString()
    }

    actual fun renameFolder(key: String, name: String): String {
        if (!isContent(key)) {
            val folder = File(key).absoluteFile.normalize()
            val target = File(folder.parentFile, name)
            check(folder.isDirectory) { "Not a folder: $folder" }
            check(!target.exists()) { "Already there: $target" }
            check(folder.renameTo(target)) { "Can't rename $folder to $name" }
            return target.path
        }
        val parent = checkNotNull(parentOf(key)) { "Can't tell where $key is" }
        check(listNow(parent).none { it.name == name }) { "Already there: $name" }
        // the provider may give the folder a new id (storage ids are paths): the key it answers with is the one to keep
        val renamed = DocumentsContract.renameDocument(resolver, documentUri(Uri.parse(key)), name)
            ?: error("Can't rename $key to $name")
        return DocumentsContract.buildDocumentUriUsingTree(treeOf(Uri.parse(key)), documentIdOf(renamed)).toString()
    }

    actual suspend fun putBackDownload(key: String): Boolean = downloadPlacingMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isContent(key)) {
                val file = File(key).absoluteFile.normalize()
                return@withContext DownloadFilesIn(file.parentFile).putBackLeftAside(file.name)
            }
            // where the storage's ids aren't paths, a file that isn't there can't be told by its id
            val folder = parentOf(key) ?: return@withContext false
            val name = documentIdOf(Uri.parse(key)).substringAfterLast('/')
            val series = DocumentFile.fromTreeUri(FileKit.context, Uri.parse(folder)) ?: return@withContext false
            SafDownloadFolder(series).putBackLeftAside(name)
        }
    }

    actual fun goesWithTheApp(key: String): Boolean {
        if (isContent(key)) return false
        val path = canonical(File(key)) ?: return false
        return appOwnFolders().any { path == it || path.startsWith(it + File.separator) }
    }

    /** The app's data (files, databases...) and its folders on shared storage (Android/data/<package>). */
    private fun appOwnFolders(): List<String> {
        val context = FileKit.context
        val external = runCatching { context.getExternalFilesDirs(null).toList() }.getOrDefault(emptyList())
        return (listOf(context.filesDir.parentFile) + external.map { it?.parentFile })
            .mapNotNull { it?.let(::canonical) }
            .distinct()
    }

    /** "App storage › offline › …" for a folder in the app's own files (its full path means nothing to people). */
    private fun appStoragePath(key: String): String? {
        val files = canonical(FileKit.context.filesDir) ?: return null
        val path = canonical(File(key)) ?: return null
        if (path != files && !path.startsWith(files + File.separator)) return null
        val parts = path.removePrefix(files).split(File.separatorChar).filter { it.isNotEmpty() }
        return (listOf(PlaceNames.current.appStorage) + parts).joinToString(" › ")
    }

    private fun canonical(file: File): String? = runCatching { file.canonicalPath }.getOrNull()

    actual fun copyFile(sourceKey: String, folderKey: String, name: String): String {
        val input = if (isContent(sourceKey)) resolver.openInputStream(Uri.parse(sourceKey))
        else File(sourceKey).inputStream()
        checkNotNull(input) { "Can't open $sourceKey" }.use { source ->
            if (!isContent(folderKey)) {
                val target = File(folderKey, name)
                target.outputStream().use { source.copyTo(it) }
                return target.absoluteFile.normalize().path
            }
            val parent = documentUri(Uri.parse(folderKey))
            // a neutral type, so the provider doesn't add an extension to the name
            val target = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
                ?: error("Can't create $name in $folderKey")
            checkNotNull(resolver.openOutputStream(target, "wt")) { "Can't write $name" }.use { source.copyTo(it) }
            return DocumentsContract.buildDocumentUriUsingTree(treeOf(Uri.parse(folderKey)), documentIdOf(target))
                .toString()
        }
    }

    actual fun deleteFolder(key: String) {
        if (!isContent(key)) {
            val folder = File(key)
            if (folder.exists()) deleteButNotThroughLinks(folder)
            return
        }
        // the storage provider deletes a folder with everything in it
        check(DocumentsContract.deleteDocument(resolver, documentUri(Uri.parse(key)))) { "Can't delete $key" }
    }

    // shared storage has no links
    actual fun realPath(key: String): String =
        if (isContent(key)) comparablePath(key) else canonical(File(key)) ?: comparablePath(key)

    actual fun fileOf(key: String): PlatformFile =
        if (isContent(key)) PlatformFile(Uri.parse(key)) else PlatformFile(File(key))

    actual fun readBytes(key: String): ByteArray {
        if (!isContent(key)) return File(key).readBytes()
        val stream = resolver.openInputStream(Uri.parse(key)) ?: error("Can't open $key")
        return stream.use { it.readBytes() }
    }

    private fun listFiles(folderKey: String): List<LocalEntry> {
        val children = File(folderKey).listFiles() ?: error("Can't read folder $folderKey")
        return children.map { file ->
            LocalEntry(
                key = file.absoluteFile.normalize().path,
                name = file.name,
                isDirectory = file.isDirectory,
                size = if (file.isDirectory) 0 else file.length(),
                lastModified = file.lastModified(),
            )
        }
    }

    private fun isContent(key: String) = key.startsWith("content://")

    private fun isTree(uri: Uri) = runCatching { DocumentsContract.getTreeDocumentId(uri) }.isSuccess

    private fun isDocument(uri: Uri) = uri.pathSegments.size >= 4 && uri.pathSegments[2] == "document"

    /** The tree a key belongs to: the key itself for a picked folder, its tree for a document inside one. */
    private fun treeOf(uri: Uri): Uri =
        DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri))

    private fun documentIdOf(uri: Uri): String =
        if (isDocument(uri)) DocumentsContract.getDocumentId(uri) else DocumentsContract.getTreeDocumentId(uri)

    /** A queryable document URI for a tree key (the tree's root folder) or a document key (itself). */
    private fun documentUri(uri: Uri): Uri =
        if (isDocument(uri)) uri else DocumentsContract.buildDocumentUriUsingTree(uri, documentIdOf(uri))

    private companion object {
        val NAME = arrayOf(Document.COLUMN_DISPLAY_NAME)
        val MIME = arrayOf(Document.COLUMN_MIME_TYPE)
        val CHILD_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}

private const val TAG = "LocalFolderAccess"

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
