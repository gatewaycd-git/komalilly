// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import snd.komga.client.sse.KomgaEvent
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.LocalLibraries.ChosenAgain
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
import kotlin.test.assertNotNull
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
        assertEquals(3, runBlocking { local.countSeries(PlatformFile(comics)) })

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
        val users = comics.walkTopDown().map { it.relativeTo(comics).path }.toSet()
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        // adding wrote the library's own .komalilly file (its name and colour); removing must leave everything
        val before = comics.walkTopDown().map { it.relativeTo(comics).path }.toSet()
        assertTrue(before.containsAll(users), "adding changed nothing of the user's")

        runBlocking {
            local.remove(id)
            delay(1_000) // any delete-files task would have run by now
        }

        assertNull(runBlocking { repos.localLibraryRepository.find(id) })
        assertNull(runBlocking { repos.libraryRepository.find(id) })
        assertEquals(before, comics.walkTopDown().map { it.relativeTo(comics).path }.toSet())
    }

    @Test
    fun askingToDeleteALocalLibrarysBooksAsDownloadsChangesNothing() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        cbz(comics.resolve("Bone/Bone 02.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        val files = comics.walkTopDown().filter { it.isFile }.map { it.relativeTo(comics).path }.toSet()
        val series = runBlocking { repos.seriesRepository.findAllByLibraryId(id) }.single()
        val books = runBlocking { repos.bookRepository.findAll(series.id) }

        runBlocking {
            // what "Delete downloaded" asks for, from a book, a series and a library
            books.forEach { env.offline.taskEmitter.deleteBook(it.id) }
            env.offline.taskEmitter.deleteSeries(series.id)
            env.offline.taskEmitter.deleteLibrary(id)
            delay(1_000) // the tasks would have run by now
        }

        assertEquals(files, comics.walkTopDown().filter { it.isFile }.map { it.relativeTo(comics).path }.toSet())
        val left = runBlocking { repos.bookRepository.findAll(series.id) }
        assertEquals(books.map { it.id }.toSet(), left.map { it.id }.toSet())
        assertEquals(setOf("Bone"), scannedSeries(id))
        assertNotNull(runBlocking { repos.libraryRepository.find(id) })
    }

    // folders of libraries

    private val shelf = temp.resolve("Shelf").apply { mkdirs() }

    /** Shelf/Comics/{Bone,Saga}, Shelf/Manga/Akira and a loose Shelf/Oneshot.cbz. */
    private fun shelfOfLibraries() {
        cbz(shelf.resolve("Comics/Bone/Bone 01.cbz"))
        cbz(shelf.resolve("Comics/Saga/Saga 01.cbz"))
        cbz(shelf.resolve("Manga/Akira/Akira 01.cbz"))
        cbz(shelf.resolve("Oneshot.cbz"))
    }

    private fun addShelf() = runBlocking {
        // the app's start-up scan, if still running, would scan the new libraries too: a folder it has open can't be
        // renamed on Windows (a rename in a test failed so, 19 Dec)
        env.offline.startupScan?.join()
        val id = assertIs<AddResult.GroupAdded>(local.addGroup(PlatformFile(shelf))).groupId
        local.rescanGroup(id).join() // waits for the first scan, which started on adding
        id
    }

    /** Library name -> its series names, for the group's libraries. */
    private fun shelfContents(groupId: String): Map<String, Set<String>> = runBlocking {
        local.rescanGroup(groupId).join()
        repos.localLibraryRepository.findAll().filter { it.groupId == groupId }.associate { member ->
            repos.libraryRepository.get(member.libraryId).name to
                repos.seriesRepository.findAllByLibraryId(member.libraryId).filterNot { it.deleted }
                    .map { it.name }.toSet()
        }
    }

    @Test
    fun aPickedFolderIsRecognisedAsAFolderOfLibraries() {
        shelfOfLibraries()
        val layout = runBlocking { local.inspect(PlatformFile(shelf)) }!!
        assertTrue(layout.looksLikeFolderOfLibraries)
        assertEquals(listOf("Comics", "Manga", "Shelf"), layout.librariesInside)
        assertEquals(3, layout.seriesAsOneLibrary)
    }

    @Test
    fun anOrdinaryLibraryIsNotTakenForAFolderOfLibraries() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        // a series of image-folder books: folders of images inside a series folder
        comics.resolve("Photos/Day 1").mkdirs()
        comics.resolve("Photos/Day 1/001.jpg").writeText("image")
        assertEquals(false, runBlocking { local.inspect(PlatformFile(comics)) }!!.looksLikeFolderOfLibraries)
    }

    @Test
    fun eachFolderIsALibraryAndLooseBooksMakeOneMore() {
        shelfOfLibraries()
        val id = addShelf()
        assertEquals(
            mapOf("Comics" to setOf("Bone", "Saga"), "Manga" to setOf("Akira"), "Shelf" to setOf("Shelf")),
            shelfContents(id),
        )
        val listed = runBlocking { env.offline.komgaApi.libraryApi.getLibraries() }.map { it.name }
        assertTrue(listed.containsAll(listOf("Comics", "Manga", "Shelf")))
    }

    @Test
    fun librariesFollowTheFoldersAtEachScan() {
        shelfOfLibraries()
        val id = addShelf()
        val manga = runBlocking { repos.localLibraryRepository.findAll() }
            .first { runBlocking { repos.libraryRepository.get(it.libraryId) }.name == "Manga" }.libraryId

        cbz(shelf.resolve("Magazines/Heavy Metal/Heavy Metal 01.cbz"))
        shelf.resolve("Comics").deleteRecursively()
        shelf.resolve("Oneshot.cbz").delete()

        assertEquals(
            mapOf("Manga" to setOf("Akira"), "Magazines" to setOf("Heavy Metal")),
            shelfContents(id),
        )
        // the folder that stayed kept its library
        assertTrue(runBlocking { repos.localLibraryRepository.find(manga) } != null)
    }

    @Test
    fun foldersInsideOrAroundAFolderOfLibrariesAreRefused() {
        shelfOfLibraries()
        addShelf()
        assertIs<AddResult.Overlaps>(add(shelf))
        assertIs<AddResult.Overlaps>(add(shelf.resolve("Comics")))
        assertIs<AddResult.Overlaps>(add(temp))
        assertIs<AddResult.Overlaps>(runBlocking { local.addGroup(PlatformFile(shelf)) })
    }

    @Test
    fun removingAFolderOfLibrariesRemovesItsLibrariesAndNoFiles() {
        shelfOfLibraries()
        val id = addShelf()
        val before = shelf.walkTopDown().map { it.relativeTo(shelf).path }.toSet()

        runBlocking {
            local.removeGroup(id)
            delay(1_000) // any delete-files task would have run by now
        }

        assertTrue(runBlocking { repos.localLibraryRepository.findAll() }.isEmpty())
        assertNull(runBlocking { repos.localLibraryRepository.findGroup(id) })
        val left = runBlocking { env.offline.komgaApi.libraryApi.getLibraries() }.map { it.name }
        assertTrue(left.none { it in setOf("Comics", "Manga", "Shelf") })
        // the library files' metadata folders may have been written; the books are all still there
        assertTrue(shelf.walkTopDown().map { it.relativeTo(shelf).path }.toSet().containsAll(before))
    }

    @Test
    fun aFolderOfLibrariesChosenAgainKeepsItsLibraries() {
        shelfOfLibraries()
        val id = addShelf()
        val idsBefore = runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet()
        val moved = temp.resolve("Moved shelf")
        assertTrue(shelf.renameTo(moved))
        runBlocking { local.rescanGroup(id).join() }
        assertEquals(LocalLibraryStatus.UNREACHABLE, runBlocking { repos.localLibraryRepository.findGroup(id) }?.status)

        runBlocking { local.relocateGroup(id, PlatformFile(moved)) }
        runBlocking { local.rescanGroup(id).join() }

        assertEquals(idsBefore, runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet())
        assertEquals(LocalLibraryStatus.READY, runBlocking { repos.localLibraryRepository.findGroup(id) }?.status)
    }

    @Test
    fun anEmptiedFolderOfLibrariesRemovesNothing() {
        shelfOfLibraries()
        val id = addShelf()
        val idsBefore = runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet()
        // everything inside gone at once: more likely a storage hiccup than meant
        shelf.listFiles()!!.forEach { it.deleteRecursively() }

        runBlocking { local.rescanGroup(id).join() }

        val members = runBlocking { repos.localLibraryRepository.findAll() }
        assertEquals(idsBefore, members.map { it.libraryId }.toSet())
        // the libraries whose folders are gone say so; the loose-books one reads the (still there) group folder
        assertTrue(members.filterNot { it.rootFilesOnly }.all { it.status == LocalLibraryStatus.UNREACHABLE })
    }

    @Test
    fun aFolderOfLibrariesThatComesBackKeepsItsLibraries() {
        shelfOfLibraries()
        val id = addShelf()
        val idsBefore = runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet()
        val away = temp.resolve("away")
        assertTrue(shelf.renameTo(away))

        runBlocking { local.rescanGroup(id).join() }
        val whileGone = runBlocking { repos.localLibraryRepository.findAll() }
        assertEquals(idsBefore, whileGone.map { it.libraryId }.toSet(), "an unreachable folder removes nothing")
        assertTrue(whileGone.all { it.status == LocalLibraryStatus.UNREACHABLE })

        assertTrue(away.renameTo(shelf)) // the drive is plugged in again
        assertEquals(
            mapOf("Comics" to setOf("Bone", "Saga"), "Manga" to setOf("Akira"), "Shelf" to setOf("Shelf")),
            shelfContents(id),
        )
        assertEquals(idsBefore, runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet())
        assertTrue(runBlocking { repos.localLibraryRepository.findAll() }.all { it.status == LocalLibraryStatus.READY })
    }

    @Test
    fun aQuietCheckFindsANewFileAndTellsOnlyWhatChanged() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        cbz(comics.resolve("Saga/Saga 01.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        val events = java.util.Collections.synchronizedList(mutableListOf<KomgaEvent>())
        val listening = CoroutineScope(Dispatchers.Default).launch { env.offline.komgaEvents.collect { events += it } }
        runBlocking {
            delay(200)
            events.clear()
            local.checkQuietly()
            delay(200)
            assertEquals(emptyList(), events.toList(), "nothing new, nothing said")

            cbz(comics.resolve("Saga/Saga 02.cbz"))
            local.checkQuietly()
            delay(200)
        }
        listening.cancel()
        val saga = runBlocking { repos.seriesRepository.findAllByLibraryId(id) }.single { it.name == "Saga" }
        assertEquals(2, saga.bookCount)
        assertEquals(setOf(saga.id), events.filterIsInstance<KomgaEvent.SeriesChanged>().map { it.seriesId }.toSet())
    }

    @Test
    fun aRenamedLibraryInAFolderOfLibrariesIsStillThatLibrary() {
        shelfOfLibraries()
        addShelf()
        val before = runBlocking { repos.localLibraryRepository.findAll() }
        val manga = before.single { it.folder.endsWith("Manga") }
        assertTrue(shelf.resolve("Manga").renameTo(shelf.resolve("Manga and more")))

        runBlocking { local.checkQuietly() }

        val after = runBlocking { repos.localLibraryRepository.findAll() }
        assertEquals(before.map { it.libraryId }.toSet(), after.map { it.libraryId }.toSet())
        val renamed = after.single { it.libraryId == manga.libraryId }
        assertTrue(renamed.folder.endsWith("Manga and more"))
        assertEquals(LocalLibraryStatus.READY, renamed.status)
        assertEquals("Manga and more", runBlocking { repos.libraryRepository.get(manga.libraryId) }.name)
        val series = runBlocking { repos.seriesRepository.findAllByLibraryId(manga.libraryId) }
        assertEquals(listOf("Akira" to false), series.map { it.name to it.deleted })
    }

    @Test
    fun aQuietCheckRemovesNoLibraryAndSaysWhichIsMissing() {
        shelfOfLibraries()
        addShelf()
        val before = runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet()
        val away = temp.resolve("Manga away")
        assertTrue(shelf.resolve("Manga").renameTo(away))

        runBlocking { local.checkQuietly() }
        assertEquals(before, runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet())
        assertEquals(listOf("Manga"), runBlocking { local.missingFolders() }.map { it.name })

        assertTrue(away.renameTo(shelf.resolve("Manga")))
        runBlocking { local.checkQuietly() }
        assertEquals(emptyList(), runBlocking { local.missingFolders() })
        assertTrue(runBlocking { repos.localLibraryRepository.findAll() }.all { it.status == LocalLibraryStatus.READY })
    }

    /** One listing that missed the files used to take the library, and the places in its books with it (27 Dec). */
    @Test
    fun aQuietCheckKeepsTheLibraryOfLooseBooksThatAreNotListed() {
        shelfOfLibraries()
        val shelfId = addShelf()
        val loose = runBlocking { repos.localLibraryRepository.findAll() }.single { it.rootFilesOnly }.libraryId
        fun looseLibraries() =
            runBlocking { repos.localLibraryRepository.findAll() }.filter { it.rootFilesOnly }.map { it.libraryId }
        val seriesBefore = runBlocking { repos.seriesRepository.findAllByLibraryId(loose) }.map { it.id }
        val away = temp.resolve("Oneshot.cbz")
        assertTrue(shelf.resolve("Oneshot.cbz").renameTo(away))

        runBlocking { local.checkQuietly() }
        assertEquals(listOf(loose), looseLibraries())

        assertTrue(away.renameTo(shelf.resolve("Oneshot.cbz")))
        runBlocking { local.checkQuietly() }
        assertEquals(listOf(loose), looseLibraries())
        val series = runBlocking { repos.seriesRepository.findAllByLibraryId(loose) }
        assertEquals(seriesBefore, series.map { it.id })
        assertTrue(series.none { it.deleted })

        // asked for, a scan takes what isn't there any more
        assertTrue(shelf.resolve("Oneshot.cbz").renameTo(away))
        runBlocking { local.rescanGroup(shelfId).join() }
        assertEquals(emptyList(), looseLibraries())
    }

    @Test
    fun aMissingFolderOfLibrariesIsSaidOnce() {
        shelfOfLibraries()
        addShelf()
        assertTrue(shelf.renameTo(temp.resolve("away")))
        assertEquals(listOf("Shelf"), runBlocking { local.missingFolders() }.map { it.name })
    }

    /**
     * fork (19 Dec, item 7): a folder whose leave to read was gone, chosen again. Only the same folder is taken: the
     * library goes on as it was (same series, nothing removed); another folder changes nothing and says which.
     */
    @Test
    fun aFolderChosenAgainIsTakenOnlyWhenItIsTheSameOne() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        assertEquals(setOf("Bone"), scannedSeries(id))
        val seriesBefore = runBlocking { repos.seriesRepository.findAllByLibraryId(id) }.map { it.id }.toSet()
        // as the app finds it when the leave is gone
        runBlocking {
            val kept = repos.localLibraryRepository.find(id)!!
            repos.localLibraryRepository.save(kept.copy(status = LocalLibraryStatus.UNREACHABLE))
        }
        val other = temp.resolve("Other").apply { mkdirs() }

        val chosenOther = runBlocking { local.chooseAgain(id.value, PlatformFile(other)) }
        val wrong = assertIs<ChosenAgain.NotThatFolder>(chosenOther)
        assertTrue("Comics" in wrong.expected, wrong.expected)
        val unchanged = runBlocking { repos.localLibraryRepository.find(id) }!!
        assertEquals(LocalLibraryStatus.UNREACHABLE, unchanged.status, "another folder changes nothing")
        assertEquals(comics.absoluteFile.normalize().path, unchanged.folder)

        assertEquals(ChosenAgain.Restored, runBlocking { local.chooseAgain(id.value, PlatformFile(comics)) })
        runBlocking {
            env.eventually("it reads again") {
                repos.localLibraryRepository.find(id)?.status == LocalLibraryStatus.READY
            }
        }
        val seriesAfter = runBlocking { repos.seriesRepository.findAllByLibraryId(id) }.map { it.id }.toSet()
        assertEquals(seriesBefore, seriesAfter, "the same series: nothing scanned anew or removed")
        assertEquals(ChosenAgain.Gone, runBlocking { local.chooseAgain("no-such-library", PlatformFile(comics)) })
    }

    @Test
    fun aFolderOfLibrariesChosenAgainBringsBackEveryLibraryInIt() {
        shelfOfLibraries()
        val id = addShelf()
        val before = runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet()
        runBlocking {
            val group = repos.localLibraryRepository.findGroup(id)!!
            repos.localLibraryRepository.saveGroup(group.copy(status = LocalLibraryStatus.UNREACHABLE))
        }

        assertIs<ChosenAgain.NotThatFolder>(runBlocking { local.chooseAgain(id, PlatformFile(comics)) })
        assertEquals(ChosenAgain.Restored, runBlocking { local.chooseAgain(id, PlatformFile(shelf)) })

        assertEquals(LocalLibraryStatus.READY, runBlocking { repos.localLibraryRepository.findGroup(id) }?.status)
        assertEquals(before, runBlocking { repos.localLibraryRepository.findAll() }.map { it.libraryId }.toSet())
    }

    /** The folder chosen went back to the old one when the scan ended (23 Dec). */
    @Test
    fun aFolderChosenWhileTheOldOneIsScannedStays() = runBlocking<Unit> {
        repeat(60) { cbz(comics.resolve("Series $it/Book 01.cbz")) }
        val new = temp.resolve("New").also { cbz(it.resolve("Bone/Bone 01.cbz")) }
        val id = assertIs<AddResult.Added>(local.add(PlatformFile(comics), "Comics")).libraryId
        env.eventually("the scan is on its way") { local.scans.value.isNotEmpty() }

        assertIs<AddResult.Added>(local.relocate(id, PlatformFile(new)))

        val folder = new.absoluteFile.normalize().path
        env.eventually("the new folder is scanned") {
            local.scans.value.isEmpty() && repos.localLibraryRepository.find(id)?.lastScanDate != null &&
                repos.seriesRepository.findAllByLibraryId(id).any { it.url.startsWith(folder) }
        }
        assertEquals(folder, repos.localLibraryRepository.find(id)?.folder)
    }

    /** What a scan says of a folder that isn't the library's any more, or of a library that is gone, isn't kept. */
    @Test
    fun aScanOfAnotherFolderChangesNothing() = runBlocking<Unit> {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        scannedSeries(id)
        val before = repos.localLibraryRepository.find(id)!!

        repos.localLibraryRepository.saveScan(id, "somewhere else", LocalLibraryStatus.UNREACHABLE)
        assertEquals(before, repos.localLibraryRepository.find(id))
        repos.localLibraryRepository.saveScan(id, before.folder, LocalLibraryStatus.UNREACHABLE)
        assertEquals(before.copy(status = LocalLibraryStatus.UNREACHABLE), repos.localLibraryRepository.find(id))
        repos.localLibraryRepository.saveScan(KomgaLibraryId("gone"), before.folder, LocalLibraryStatus.READY)
        assertEquals(null, repos.localLibraryRepository.find(KomgaLibraryId("gone")))
    }

    /** "Choose folder" for a library that is there already refuses what adding one refuses (23 Dec). */
    @Test
    fun choosingTheDownloadFolderOrAnotherLibrarysForALibraryIsRefused() {
        cbz(comics.resolve("Bone/Bone 01.cbz"))
        val other = temp.resolve("Other").also { cbz(it.resolve("Saga/Saga 01.cbz")) }
        val id = assertIs<AddResult.Added>(add(comics)).libraryId
        assertIs<AddResult.Added>(add(other, "The other one"))
        shelfOfLibraries()
        val group = addShelf()
        val inDownloads = env.downloads.resolve("server").apply { mkdirs() }

        for (folder in listOf(env.downloads, inDownloads, env.downloads.parentFile)) runBlocking {
            assertIs<AddResult.Downloads>(local.relocate(id, PlatformFile(folder)), folder.path)
            assertIs<AddResult.Downloads>(local.relocateGroup(group, PlatformFile(folder)), folder.path)
        }
        runBlocking {
            assertEquals(AddResult.Overlaps("The other one"), local.relocate(id, PlatformFile(other)))
            assertEquals(AddResult.Overlaps("The other one"), local.relocateGroup(group, PlatformFile(other)))
            assertEquals(AddResult.Overlaps(shelf.name), local.relocate(id, PlatformFile(shelf)))
        }
        val folder = runBlocking { repos.localLibraryRepository.find(id) }?.folder
        assertEquals(comics.absoluteFile.normalize().path, folder)
    }
}
