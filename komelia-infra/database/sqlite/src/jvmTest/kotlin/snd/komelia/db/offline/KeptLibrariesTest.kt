// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.LocalSidecars
import snd.komelia.offline.sync.model.DownloadEvent
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A removed server's downloads kept as local libraries move with the download location (the user, 6 Dec), keeping
 * their books (same ids, so reading progress stays); and the location can't be in or around a local library.
 */
class KeptLibrariesTest : TwoServersTest() {
    private val kept: KeptLibraries = checkNotNull(env.offline.keptLibraries)
    private val elsewhere = createTempDirectory("komalilly-kept-elsewhere").toFile()
    private val host = friend.url.substringAfter("://").substringBefore(':')

    @AfterTest
    fun removeElsewhere() {
        elsewhere.deleteRecursively()
    }

    /** The friend server's book downloaded, the server logged out of and removed, its downloads kept. */
    private suspend fun keptLibrary() = run {
        bothReady()
        assertIs<DownloadEvent.BookDownloadCompleted>(
            env.offline.downloadService.downloadBook(friendBookId).toList().last()
        )
        env.offline.savedServers!!.signedOut(friend.url)
        env.eventually("its connection ended") { friend.url !in connections.all.value }
        val id = assertNotNull(repos.mediaServerRepository.findByUrl(friend.url)).id
        checkNotNull(env.offline.serverRemoval).removeKeepingDownloads(id)
        // a folder of libraries: its library is found by its first scan
        env.eventually("its library is found") { env.offline.localLibraries!!.overview().isNotEmpty() }
        val local = env.offline.localLibraries!!.overview().single()
        env.eventually("its book is found by the scan") {
            repos.bookRepository.findAllIdsByLibraryId(local.libraryId).isNotEmpty()
        }
        local
    }

    private fun filesUnder(folder: java.io.File) =
        folder.walkTopDown().filter { it.isFile }.map { it.relativeTo(folder).invariantSeparatorsPath }.sorted()
            .toList() // sorted: Linux lists a folder in no fixed order, unlike Windows

    @Test
    fun aKeptLibraryMovesWithTheDownloadsAndKeepsItsBooks() = runBlocking<Unit> {
        val local = keptLibrary()
        val booksBefore = repos.bookRepository.findAllIdsByLibraryId(local.libraryId).toSet()
        val filesBefore = filesUnder(env.downloads.resolve("$host (kept)"))

        val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertEquals(KeptLibraries.Result(moved = 1, failed = 0), result)
        assertEquals(filesBefore, filesUnder(elsewhere.resolve("$host (kept)")), "every file, in the same folders")
        assertFalse(env.downloads.resolve("$host (kept)").exists(), "the old folder is gone")
        val moved = assertNotNull(repos.localLibraryRepository.find(local.libraryId))
        assertTrue(moved.folder.startsWith(elsewhere.path), "the library is read from the new place: ${moved.folder}")
        assertEquals(booksBefore, repos.bookRepository.findAllIdsByLibraryId(local.libraryId).toSet(), "same books")
        for (id in booksBefore) {
            val book = assertNotNull(repos.bookRepository.find(id))
            assertFalse(book.deleted, "${book.name} is still there")
            assertTrue(book.url.startsWith(elsewhere.path), "${book.name} is read from the new place: ${book.url}")
        }
    }

    @Test
    fun yourOwnFilesInAKeptFolderMoveToo() = runBlocking<Unit> {
        keptLibrary()
        val old = env.downloads.resolve("$host (kept)")
        old.resolve("notes.txt").writeText("mine")
        old.resolve(".hidden").writeText("mine too")
        old.walkTopDown().first { it.isDirectory && it != old }.resolve("cover.jpg").writeBytes(ByteArray(7))
        val filesBefore = filesUnder(old)

        kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertEquals(filesBefore, filesUnder(elsewhere.resolve("$host (kept)")), "every file, the user's too")
        assertEquals("mine", elsewhere.resolve("$host (kept)/notes.txt").readText())
    }

    @Test
    fun aKeptFolderSaysSoInItsOwnFileAndIsKnownByItAfterARename() = runBlocking<Unit> {
        keptLibrary()
        val keptFolder = env.downloads.resolve("$host (kept)")
        val marker = keptFolder.resolve(LocalSidecars.FOLDER).resolve(LocalSidecars.SERVER_FILE)
        assertTrue(assertNotNull(LocalSidecars.parseServer(marker.readText())).kept)
        // renamed in a file manager, then chosen again for its libraries
        val renamed = env.downloads.resolve("Friend's comics")
        assertTrue(keptFolder.renameTo(renamed))
        val group = env.offline.localLibraries!!.groupOverview().single()
        assertIs<LocalLibraries.AddResult.GroupAdded>(
            env.offline.localLibraries!!.relocateGroup(group.id, PlatformFile(renamed))
        )

        val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertEquals(KeptLibraries.Result(moved = 1, failed = 0), result)
    }

    @Test
    fun aKeptFolderAlreadyThereGetsANumber() = runBlocking<Unit> {
        keptLibrary()
        elsewhere.resolve("$host (kept)").mkdirs()

        kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertTrue(filesUnder(elsewhere.resolve("$host (kept 2)")).isNotEmpty())
    }

    @Test
    fun whenItCantBeCopiedItStaysWhereItWas() = runBlocking<Unit> {
        val local = keptLibrary()
        val folderBefore = assertNotNull(repos.localLibraryRepository.find(local.libraryId)).folder
        // a file where the new folder should be: nothing can be written into it
        val notAFolder = elsewhere.resolve("file.txt").apply { writeText("x") }

        val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(notAFolder))

        assertEquals(KeptLibraries.Result(moved = 0, failed = 1), result)
        assertEquals(folderBefore, repos.localLibraryRepository.find(local.libraryId)?.folder)
        assertTrue(filesUnder(env.downloads.resolve("$host (kept)")).isNotEmpty(), "its files are where they were")
    }

    @Test
    fun aFolderYouAddedIsNeverMoved() = runBlocking<Unit> {
        bothReady()
        val mine = env.folder.resolve("MyComics/Saga").apply { mkdirs() }.parentFile
        mine.resolve("Saga/Saga 01.cbz").writeBytes(ByteArray(10))
        val added = env.offline.localLibraries!!.add(PlatformFile(mine), "My comics")
        assertIs<LocalLibraries.AddResult.Added>(added)

        val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertEquals(KeptLibraries.Result(0, 0), result)
        assertTrue(mine.resolve("Saga/Saga 01.cbz").exists())
    }

    @Test
    fun theDownloadLocationCantBeInOrAroundALibraryYouAdded() = runBlocking<Unit> {
        bothReady()
        val mine = env.folder.resolve("MyComics").apply { resolve("Saga").mkdirs() }
        assertIs<LocalLibraries.AddResult.Added>(env.offline.localLibraries!!.add(PlatformFile(mine), "My comics"))
        val current = PlatformFile(env.downloads)

        val inside = kept.downloadLocationClash(PlatformFile(mine.resolve("Saga")), current, keptMove = true)
        val itself = kept.downloadLocationClash(PlatformFile(mine), current, keptMove = true)
        val around = kept.downloadLocationClash(PlatformFile(env.folder), current, keptMove = true)
        val apart = kept.downloadLocationClash(PlatformFile(elsewhere), current, keptMove = true)

        assertEquals(KeptLibraries.Clash("My comics", holdsIt = false), inside)
        assertEquals(KeptLibraries.Clash("My comics", holdsIt = false), itself)
        assertEquals(KeptLibraries.Clash("My comics", holdsIt = true), around)
        assertNull(apart)
    }

    @Test
    fun keptLibrariesMovingAlongDontStandInTheWay() = runBlocking<Unit> {
        keptLibrary()
        // a folder holding the download location holds its kept libraries too
        val around = PlatformFile(env.downloads.parentFile)
        val current = PlatformFile(env.downloads)

        assertNull(kept.downloadLocationClash(around, current, keptMove = true), "they move along")
        assertEquals(
            KeptLibraries.Clash(host, holdsIt = true),
            kept.downloadLocationClash(around, current, keptMove = false),
            "with Move downloads off they'd stay, inside the new location",
        )
        val intoKept = PlatformFile(env.downloads.resolve("$host (kept)"))
        assertEquals(
            KeptLibraries.Clash("Friend Comics", holdsIt = true),
            kept.downloadLocationClash(intoKept, current, keptMove = true),
            "never into a kept folder itself",
        )
    }

    /** The folder a link in a kept library led to was emptied when the library moved (23 Dec): the user's own files. */
    @Test
    fun whatALinkInAKeptFolderLeadsToStays() = runBlocking<Unit> {
        keptLibrary()
        val mine = createTempDirectory("komalilly-mine").toFile()
        mine.resolve("My only copy.cbz").writeText("precious")
        val folder = env.downloads.resolve("$host (kept)")
        linkFolder(folder.resolve("My comics"), mine)

        val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

        assertEquals(KeptLibraries.Result(moved = 1, failed = 0), result)
        assertEquals("precious", mine.resolve("My only copy.cbz").readText())
        assertFalse(folder.exists(), "the old folder is gone")
        assertEquals("precious", elsewhere.resolve("$host (kept)/My comics/My only copy.cbz").readText())
        mine.deleteRecursively()
    }

    /** Copying what such a link leads to would go on until the disk is full. */
    @Test
    fun aLinkLeadingBackToItsOwnFolderKeepsTheLibraryWhereItIs() = runBlocking<Unit> {
        val local = keptLibrary()
        val folder = env.downloads.resolve("$host (kept)")
        for (to in listOf(folder, elsewhere)) {
            val before = assertNotNull(repos.localLibraryRepository.find(local.libraryId)).folder
            val link = folder.resolve("Round again")
            linkFolder(link, to)

            val result = kept.moveAll(PlatformFile(env.downloads), PlatformFile(elsewhere))

            assertEquals(KeptLibraries.Result(moved = 0, failed = 1), result, "a link to $to")
            assertEquals(before, assertNotNull(repos.localLibraryRepository.find(local.libraryId)).folder)
            assertEquals(emptyList(), elsewhere.list().orEmpty().toList(), "the half-made copy is removed")
            assertTrue(link.delete())
        }
        assertTrue(filesUnder(folder).any { it.endsWith(".cbz") })
    }
}
