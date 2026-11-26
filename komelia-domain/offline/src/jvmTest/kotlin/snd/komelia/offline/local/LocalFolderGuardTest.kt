// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalFolderGuardTest {

    @Test
    fun fileInsideALocalFolderIsProtected() {
        assertTrue(LocalFolderGuard.isInside("/books/Comics/Bone/Bone 01.cbz", "/books/Comics"))
        assertTrue(LocalFolderGuard.isInside("""C:\Books\Comics\Bone\Bone 01.cbz""", """C:\Books\Comics"""))
        assertTrue(LocalFolderGuard.isInside("/books/Comics/Bone/Bone 01.cbz", "/books/Comics/"))
        assertTrue(LocalFolderGuard.isInside("/books/Comics", "/books/Comics"))
    }

    @Test
    fun documentInsideAPickedAndroidTreeIsProtected() {
        val tree = "content://com.android.externalstorage.documents/tree/primary%3ABooks%2FComics"
        val doc = "$tree/document/primary%3ABooks%2FComics%2FBone%2FBone%2001.cbz"
        assertTrue(LocalFolderGuard.isInside(doc, tree))
        assertTrue(LocalFolderGuard.isInside(doc, listOf("/somewhere/else", tree)))
    }

    @Test
    fun documentInsideALibraryOfAFolderOfLibrariesIsProtected() {
        // the library's folder is a document inside the picked tree; its files continue with an encoded separator
        val tree = "content://com.android.externalstorage.documents/tree/primary%3ABooks%2FShelf"
        val library = "$tree/document/primary%3ABooks%2FShelf%2FComics%202"
        val book = "$library%2FBone%2FBone%2001.cbz"
        assertTrue(LocalFolderGuard.isInside(book, library))
        assertTrue(LocalFolderGuard.isInside("$library%2fBone%2fBone%2001.cbz", library))
        assertTrue(LocalFolderGuard.isInside(book, tree))
        // a sibling with the same start is still not inside
        assertFalse(LocalFolderGuard.isInside("$tree/document/primary%3ABooks%2FShelf%2FComics%2020%2Fa.cbz", library))
    }

    @Test
    fun siblingFolderWithTheSamePrefixIsNotProtected() {
        assertFalse(LocalFolderGuard.isInside("/books/Comics2/Bone 01.cbz", "/books/Comics"))
        assertFalse(
            LocalFolderGuard.isInside(
                "content://x/tree/primary%3ABooks%2FComics2/document/primary%3ABooks%2FComics2%2Fa.cbz",
                "content://x/tree/primary%3ABooks%2FComics",
            )
        )
    }

    @Test
    fun downloadsAreNotProtected() {
        val download = "/data/app/files/offline/server/Comics/Saga/1.cbz"
        assertFalse(LocalFolderGuard.isInside(download, listOf("/books/Comics")))
        assertFalse(LocalFolderGuard.isInside("/books/Comics/x.cbz", listOf()))
        assertFalse(LocalFolderGuard.isInside("/books/Comics/x.cbz", ""))
    }
}
