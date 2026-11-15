// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

/**
 * The app never deletes, moves or changes a book file in a local library. Deleting a download also removes its
 * emptied parent folders, so file deletion checks here first: a location inside any local library folder is refused.
 *
 * Keys are location keys: absolute paths (desktop, Android app storage) or content URIs (Android folder picker). A
 * document inside a picked tree has a URI that starts with the tree's URI followed by "/document/".
 */
object LocalFolderGuard {

    fun isInside(fileKey: String, localFolders: Collection<String>): Boolean =
        localFolders.any { folder -> isInside(fileKey, folder) }

    fun isInside(fileKey: String, folder: String): Boolean {
        val root = folder.trimEnd('/', '\\')
        // a boundary has to follow the folder, so "/books/Comics" doesn't claim "/books/Comics2/x.cbz"
        return root.isNotEmpty() && fileKey.startsWith(root) &&
            (fileKey.length == root.length || fileKey[root.length] == '/' || fileKey[root.length] == '\\')
    }
}
