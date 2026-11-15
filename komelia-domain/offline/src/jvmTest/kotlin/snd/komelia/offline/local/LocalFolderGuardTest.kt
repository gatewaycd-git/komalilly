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
