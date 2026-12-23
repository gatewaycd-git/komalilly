// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A new download taking the old one's place where the storage can only rename and delete, as with a picked folder. */
class DownloadPlacingTest {
    /** Files by name, with their content; [refuses] says which renames the storage doesn't do. */
    private class Folder(vararg files: Pair<String, String>) : DownloadFolder<String> {
        val files = mutableMapOf(*files)
        var refuses: (from: String, to: String) -> Boolean = { _, _ -> false }
        var refusesToDelete: (String) -> Boolean = { false }

        /** The copies of the book there were at the least, at any moment. */
        var fewestWholeCopies = Int.MAX_VALUE

        override fun find(name: String) = name.takeIf { it in files }
        override fun rename(file: String, name: String): String? {
            if (refuses(file, name)) return null
            check(name !in files) { "$name is there already" }
            files[name] = files.remove(file)!!
            count()
            return name
        }

        override fun delete(file: String): Boolean {
            if (refusesToDelete(file)) return false
            files.remove(file)
            count()
            return true
        }

        private fun count() { fewestWholeCopies = minOf(fewestWholeCopies, files.size) }
    }

    @Test
    fun `a first download gets its name`() {
        val folder = Folder(PART to "new")
        assertEquals(BOOK, folder.putInPlace(PART, BOOK))
        assertEquals(mapOf(BOOK to "new"), folder.files)
    }

    @Test
    fun `a new copy takes the old one's place, which goes last`() {
        val folder = Folder(BOOK to "old", PART to "new", "Other.cbz" to "other")
        folder.putInPlace(PART, BOOK)
        assertEquals(mapOf(BOOK to "new", "Other.cbz" to "other"), folder.files)
    }

    @Test
    fun `when the new copy can't have its name the old one stays`() {
        val folder = Folder(BOOK to "old", PART to "new")
        folder.refuses = { from, _ -> from == PART }
        assertFailsWith<DownloadNotSavedException> { folder.putInPlace(PART, BOOK) }
        assertEquals(mapOf(BOOK to "old", PART to "new"), folder.files)
        assertEquals(2, folder.fewestWholeCopies, "nothing was deleted on the way")
    }

    @Test
    fun `when the old copy can't be moved aside nothing is changed`() {
        val folder = Folder(BOOK to "old", PART to "new")
        folder.refuses = { from, _ -> from == BOOK }
        assertFailsWith<DownloadNotSavedException> { folder.putInPlace(PART, BOOK) }
        assertEquals(mapOf(BOOK to "old", PART to "new"), folder.files)
    }

    @Test
    fun `when the storage refuses everything half way the old copy is put back later`() {
        val folder = Folder(BOOK to "old", PART to "new")
        folder.refuses = { _, to -> to == BOOK }
        assertFailsWith<DownloadNotSavedException> { folder.putInPlace(PART, BOOK) }
        assertEquals("old", folder.files[ASIDE])
        assertFalse(folder.putBackLeftAside(BOOK), "not while it still refuses")

        folder.refuses = { _, _ -> false }
        assertTrue(folder.putBackLeftAside(BOOK))
        assertEquals("old", folder.files[BOOK])
        assertFalse(ASIDE in folder.files)
    }

    @Test
    fun `an old copy left aside doesn't take a newer one's place, and goes with the next download`() {
        val folder = Folder(BOOK to "newer", ASIDE to "oldest", PART to "newest")
        assertFalse(folder.putBackLeftAside(BOOK))
        folder.putInPlace(PART, BOOK)
        assertEquals(mapOf(BOOK to "newest"), folder.files)
    }

    @Test
    fun `an old copy that can't be deleted doesn't fail the download`() {
        val folder = Folder(BOOK to "old", PART to "new")
        folder.refusesToDelete = { it == ASIDE }
        folder.putInPlace(PART, BOOK)
        assertEquals(mapOf(BOOK to "new", ASIDE to "old"), folder.files)
    }

    @Test
    fun `the same with real files`() {
        val dir = Files.createTempDirectory("placing").toFile()
        try {
            dir.resolve(BOOK).writeText("old")
            dir.resolve(PART).writeText("new")
            DownloadFilesIn(dir).putInPlace(dir.resolve(PART), BOOK)
            assertEquals(listOf(BOOK), dir.list()!!.toList())
            assertEquals("new", dir.resolve(BOOK).readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val BOOK = "Volume 01.cbz"
        const val PART = BOOK + PARTIAL_DOWNLOAD_SUFFIX
        const val ASIDE = BOOK + REPLACED_DOWNLOAD_SUFFIX
    }
}
