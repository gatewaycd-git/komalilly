// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import io.github.vinceglb.filekit.AndroidFile
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
        val tree = Uri.parse(folderKey)
        val permitted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        permitted && runCatching {
            resolver.query(documentUri(tree), MIME, null, null, null)?.use { c ->
                c.moveToFirst() && c.getString(0) == Document.MIME_TYPE_DIR
            } == true
        }.getOrDefault(false)
    }

    actual suspend fun list(folderKey: String): List<LocalEntry> = withContext(Dispatchers.IO) {
        if (!isContent(folderKey)) return@withContext listFiles(folderKey)
        val uri = Uri.parse(folderKey)
        val tree = treeOf(uri)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentIdOf(uri))
        val cursor = resolver.query(children, CHILD_COLUMNS, null, null, null)
            ?: error("Can't read folder $folderKey")
        cursor.use { c ->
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

    actual fun locationKey(file: PlatformFile): String = when (val f = file.androidFile) {
        is AndroidFile.FileWrapper -> f.file.absoluteFile.normalize().path
        is AndroidFile.UriWrapper -> f.uri.toString()
    }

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
