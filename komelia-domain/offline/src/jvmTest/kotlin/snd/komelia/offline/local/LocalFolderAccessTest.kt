// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reading a local library folder in place on desktop (plain files). */
class LocalFolderAccessTest {
    private val temp: File = createTempDirectory("komalilly-folder-access").toFile()
    private val library = temp.resolve("Comics").apply { mkdirs() }
    private val access = LocalFolderAccess()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    private fun key(): String = checkNotNull(access.keyOf(PlatformFile(library)))

    @Test
    fun aPickedFolderGetsAKeyAndItsName() = runBlocking {
        assertEquals(library.absoluteFile.normalize().path, key())
        assertEquals("Comics", access.displayName(key()))
    }

    @Test
    fun onADesktopNothingGoesWithTheApp() {
        // a desktop app's folders stay when it's uninstalled: no note about it on any card
        assertEquals(false, access.goesWithTheApp(key()))
    }

    @Test
    fun aFileIsNotAFolder() {
        val file = temp.resolve("loose.cbz").apply { writeText("x") }
        assertNull(access.keyOf(PlatformFile(file)))
    }

    @Test
    fun listingShowsSeriesFoldersAndBookFilesWithSizes() = runBlocking {
        val bone = library.resolve("Bone").apply { mkdirs() }
        bone.resolve("Bone 01.cbz").writeText("12345")
        library.resolve("notes.txt").writeText("ab")

        val top = access.list(key()).sortedBy { it.name }
        assertEquals(listOf("Bone", "notes.txt"), top.map { it.name })
        assertTrue(top[0].isDirectory)
        assertFalse(top[1].isDirectory)
        assertEquals(2, top[1].size)

        val books = access.list(top[0].key)
        assertEquals(listOf("Bone 01.cbz"), books.map { it.name })
        assertEquals(5, books.single().size)
        assertTrue(books.single().lastModified > 0)
        assertContentEquals("12345".toByteArray(), access.readBytes(books.single().key))
        assertEquals(books.single().key, access.fileOf(books.single().key).file.absoluteFile.normalize().path)
    }

    @Test
    fun everythingListedCountsAsInsideTheLibraryForTheDeleteGuard() = runBlocking {
        library.resolve("Bone").apply { mkdirs() }.resolve("Bone 01.cbz").writeText("x")
        val series = access.list(key()).single()
        val book = access.list(series.key).single()
        assertTrue(LocalFolderGuard.isInside(series.key, key()))
        assertTrue(LocalFolderGuard.isInside(book.key, key()))
    }

    @Test
    fun aMissingFolderIsUnreachable() = runBlocking {
        val k = key()
        assertTrue(access.isReachable(k))
        library.deleteRecursively()
        assertFalse(access.isReachable(k))
    }

    /** What a link in a deleted folder led to was deleted with it (23 Dec): the user's own files, elsewhere. */
    @Test
    fun deletingAFolderNeverGoesThroughALink() {
        val mine = temp.resolve("Mine").apply { resolve("Deep").mkdirs() }
        mine.resolve("My only copy.cbz").writeText("precious")
        mine.resolve("Deep/Another.cbz").writeText("precious too")
        val old = library.resolve("Bone").apply { mkdirs() }
        old.resolve("Bone 01.cbz").writeText("x")
        linkFolder(old.resolve("My comics"), mine)
        linkFolder(old.resolve("Nowhere"), temp.resolve("Gone").apply { mkdirs() })
        temp.resolve("Gone").delete()

        access.deleteFolder(old.path)

        assertFalse(old.exists())
        assertEquals("precious", mine.resolve("My only copy.cbz").readText())
        assertEquals("precious too", mine.resolve("Deep/Another.cbz").readText())
    }

    @Test
    fun aLinkGivenToDeleteGoesItself() {
        val mine = temp.resolve("Mine").apply { mkdirs() }
        mine.resolve("My only copy.cbz").writeText("precious")
        val link = library.resolve("My comics")
        linkFolder(link, mine)
        assertEquals(access.realPath(mine.path), access.realPath(link.path))

        access.deleteFolder(link.path)

        assertFalse(link.exists())
        assertTrue(mine.resolve("My only copy.cbz").exists())
    }

    @Test
    fun deletingAFolderTakesEverythingInItAlsoWhatIsReadOnly() {
        library.resolve("A/B/C").mkdirs()
        library.resolve("A/B/x.cbz").writeText("x")
        library.resolve("A/read only.cbz").apply { writeText("x") }.setReadOnly()
        access.deleteFolder(library.path)
        assertFalse(library.exists())
        access.deleteFolder(library.path) // not there: nothing to do
    }
}
