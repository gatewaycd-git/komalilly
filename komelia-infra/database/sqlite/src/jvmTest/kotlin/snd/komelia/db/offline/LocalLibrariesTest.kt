// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.library.KomgaLibraryId
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Adding, renaming, scanning and removing local libraries through the app's offline module. */
class LocalLibrariesTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val local = env.offline.localLibraries!!
    private val temp: File = createTempDirectory("komalilly-libraries").toFile()
    private val comics = temp.resolve("Comics").apply { mkdirs() }

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
        }
    }

    private fun add(folder: File, name: String = folder.name) = runBlocking { local.add(PlatformFile(folder), name) }

    private fun scannedSeries(id: KomgaLibraryId) = runBlocking {
        env.eventually("the scan finishes") {
            repos.localLibraryRepository.find(id)?.status == LocalLibraryStatus.READY && local.scans.value.isEmpty() &&
                repos.localLibraryRepository.find(id)?.lastScanDate != null
        }
        repos.seriesRepository.findAllByLibraryId(id).map { it.name }.toSet()
    }

    @Test
    fun aFolderIsAddedAndScannedInTheBackground() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        cbz(comics.resolve("Saga/Saga 01.cbz"))
        comics.resolve("Empty").mkdirs()
        assertEquals("Comics", runBlocking { local.suggestedName(PlatformFile(comics)) })
        assertEquals(3, runBlocking { local.countSeriesFolders(PlatformFile(comics)) })

        val added = assertIs<AddResult.Added>(add(comics, "My comics"))

        assertEquals(setOf("Bone", "Saga", "Empty"), scannedSeries(added.libraryId))
        assertEquals("My comics", runBlocking { repos.libraryRepository.get(added.libraryId) }.name)
        val listed = runBlocking { env.offline.komgaApi.libraryApi.getLibraries() }.map { it.name }
        assertTrue("My comics" in listed)
    }

    @Test
    fun overlappingFoldersAndTheDownloadFolderAreRefused() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        assertIs<AddResult.Added>(add(comics))
        assertIs<AddResult.Overlaps>(add(comics))
        assertIs<AddResult.Overlaps>(add(comics.resolve("Bone")))
        assertIs<AddResult.Overlaps>(add(temp))
        assertIs<AddResult.Downloads>(add(env.downloads))
        assertIs<AddResult.Downloads>(add(env.downloads.resolve("server").apply { mkdirs() }))
        assertIs<AddResult.NotAFolder>(add(comics.resolve("Bone/Bone 01.cbz")))
    }

    @Test
    fun renamingChangesOnlyTheName() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        runBlocking { local.rename(id, "  Graphic novels ") }
        assertEquals("Graphic novels", runBlocking { repos.libraryRepository.get(id) }.name)
        assertEquals(setOf("Bone"), scannedSeries(id))
    }

    @Test
    fun aFolderThatIsGoneShowsAsUnreachable() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        val away = temp.resolve("away")
        assertTrue(comics.renameTo(away))

        runBlocking { local.rescan(id).join() }

        assertEquals(LocalLibraryStatus.UNREACHABLE, runBlocking { repos.localLibraryRepository.find(id) }?.status)
        assertTrue(away.renameTo(comics))
        runBlocking { local.rescan(id).join() }
        assertEquals(LocalLibraryStatus.READY, runBlocking { repos.localLibraryRepository.find(id) }?.status)
    }

    @Test
    fun removingALibraryLeavesEveryFileWhereItIs() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        cbz(comics.resolve("Bone/Bone 02.cbz"))
        comics.resolve("Bone/.komalilly").mkdirs()
        comics.resolve("Bone/.komalilly/Bone 01.cbz.json").writeText("""{"format":"komalilly-book"}""")
        val before = comics.walkTopDown().map { it.relativeTo(comics).path }.toSet()
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)

        runBlocking {
            local.remove(id)
            delay(1_000) // any delete-files task would have run by now
        }

        assertNull(runBlocking { repos.localLibraryRepository.find(id) })
        assertNull(runBlocking { repos.libraryRepository.find(id) })
        assertEquals(before, comics.walkTopDown().map { it.relativeTo(comics).path }.toSet())
    }
}
