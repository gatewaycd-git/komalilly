// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.local.FolderMarkers.Marked
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.LocalSidecars
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.user.KomgaUserId
import java.io.File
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
 * Downloads say what each folder above a series is (the user, 6 Dec): the download folder, a server's folder, a
 * library's. Any of them, taken elsewhere (a reinstall, another device) and added, comes back right: a server with
 * its name and colour and its libraries as libraries, a library with its name and where it came from.
 */
class FolderMarkersTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val writer = assertNotNull(env.offline.downloadSidecars)
    private val local = assertNotNull(env.offline.localLibraries)
    private val elsewhere: File = createTempDirectory("komalilly-markers-elsewhere").toFile()

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1).apply { pageRead = 2 }

    private val serverFolder = "127.0.0.1_${komga.url.substringAfterLast(':')}"
    private val libraryFolder = "$serverFolder/Comics [lib1]"

    @AfterTest
    fun cleanup() {
        env.close()
        elsewhere.deleteRecursively()
    }

    /** Volume 1 downloaded from a server named Heather, in teal. */
    private fun downloaded() = runBlocking {
        env.offline.downloadService.downloadBook(KomgaBookId(volume1.id)).toList()
        val server = assertNotNull(env.repositories.mediaServerRepository.findByUrl(komga.url))
        env.offline.savedServers!!.setLook(server.id, "Heather", TEAL)
        env.repositories.offlineSettingsRepository.putUserId(KomgaUserId(FakeKomga.USER_ID))
        writer.writeBook(KomgaBookId(volume1.id))
    }

    private fun marker(folder: String, file: String) =
        env.downloads.resolve(folder).resolve(LocalSidecars.FOLDER).resolve(file)

    private fun marker(folder: File, file: String) = folder.resolve(LocalSidecars.FOLDER).resolve(file)

    /** [folder] of the downloads, copied elsewhere: all that's left of it after a reinstall, or on another device. */
    private fun copied(folder: String, name: String): File =
        env.downloads.resolve(folder).copyRecursively(elsewhere.resolve(name)).let { elsewhere.resolve(name) }

    private suspend fun scanned() = env.eventually("the scans finish") {
        local.scans.value.isEmpty() && local.groupScans.value.isEmpty() &&
            env.repositories.localLibraryRepository.findAll().all { it.status == LocalLibraryStatus.READY }
    }

    @Test
    fun aDownloadSaysWhatEachFolderAboveItIs() {
        downloaded()

        assertNotNull(LocalSidecars.parseDownloads(marker("", LocalSidecars.DOWNLOADS_FILE).readText()))
        val serverFile = marker(serverFolder, LocalSidecars.SERVER_FILE).readText()
        val server = assertNotNull(LocalSidecars.parseServer(serverFile))
        assertEquals(komga.url, server.url)
        assertEquals("Heather", server.name)
        assertEquals(TEAL, server.colour)
        assertFalse(server.kept)
        val library =
            assertNotNull(LocalSidecars.parseLibrary(marker(libraryFolder, LocalSidecars.LIBRARY_FILE).readText()))
        assertEquals("Comics", library.name)
        assertEquals("lib1", library.komga?.libraryId)
        assertEquals("Heather", library.komga?.serverName)
    }

    @Test
    fun theWholeDownloadFolderAddedBackGivesEachServerAsAFolderOfLibraries() = runBlocking {
        downloaded()
        val folder = PlatformFile(copied("", "Downloads"))

        val marked = assertIs<Marked.Downloads>(local.marked(folder))
        val server = marked.servers.single()
        assertEquals("Heather", server.name)
        assertEquals(TEAL, server.colour)
        assertIs<AddResult.DownloadsAdded>(local.addDownloads(folder, marked.servers))
        env.eventually("its library is found") { local.groupOverview().singleOrNull()?.libraries?.isNotEmpty() == true }
        scanned()

        val group = local.groupOverview().single()
        assertEquals("Heather", group.name)
        assertEquals(TEAL, group.colour)
        // its library is a library (not a series of one big library), named as on the server
        val library = group.libraries.single()
        assertEquals("Comics", library.name)
        val series = env.repositories.seriesRepository.findAllByLibraryId(library.libraryId).single()
        assertEquals("Saga", env.repositories.seriesMetadataRepository.find(series.id)?.title)
    }

    @Test
    fun aServersFolderAddedOnItsOwnBringsItsNameAndColour() = runBlocking {
        downloaded()

        val marked = assertIs<Marked.Server>(local.marked(PlatformFile(copied(serverFolder, "Heather"))))

        assertEquals("Heather", marked.folder.name)
        assertEquals(TEAL, marked.folder.colour)
        assertFalse(marked.folder.kept)
    }

    @Test
    fun aLibrarysFolderAddedOnItsOwnIsNamedAndSaysWhereItCameFrom() = runBlocking {
        downloaded()
        val folder = PlatformFile(copied(libraryFolder, "Comics [lib1]"))

        val marked = assertIs<Marked.Library>(local.marked(folder))
        assertEquals("Comics", marked.name)
        assertEquals("Heather", marked.serverName)
        assertEquals(TEAL, marked.serverColour)
        val added = assertIs<AddResult.Added>(local.add(folder, marked.name))
        env.eventually("its series is found") {
            env.repositories.seriesRepository.findAllByLibraryId(added.libraryId).isNotEmpty()
        }
        scanned()

        val overview = local.overview().single { it.libraryId == added.libraryId }
        assertEquals("Comics", overview.name)
        assertEquals("Heather", overview.cameFrom)
        val book = env.repositories.bookRepository.findAll(
            env.repositories.seriesRepository.findAllByLibraryId(added.libraryId).single().id
        ).single()
        assertEquals(2, env.repositories.readProgressRepository.find(book.id, LocalDevice.USER_ID)?.page)
    }

    @Test
    fun anOrdinaryFolderIsJustAFolder() = runBlocking {
        val folder = elsewhere.resolve("My comics/Saga").apply { mkdirs() }.parentFile

        assertNull(local.marked(PlatformFile(folder)))
    }

    /** A folder of the user's: a series with a book, and a note of theirs that must stay as it is. */
    private fun myFolder(name: String): File = elsewhere.resolve(name).apply {
        resolve("Saga").mkdirs()
        resolve("Saga/Saga 01.cbz").writeBytes(ByteArray(10))
        resolve("notes.txt").writeText("mine")
    }

    /** Every file in [folder] that isn't the app's own (.komalilly). */
    private fun usersFiles(folder: File) = folder.walkTopDown().filter { it.isFile }
        .map { it.relativeTo(folder).invariantSeparatorsPath }.filterNot { ".komalilly" in it.split('/') }
        .sorted().toList()

    @Test
    fun aLibraryYouAddKeepsItsNameAndColourInItsFolder() = runBlocking {
        val mine = myFolder("My comics")
        val before = usersFiles(mine)
        val added = assertIs<AddResult.Added>(local.add(PlatformFile(mine), "Shelf"))

        local.setLook(added.libraryId, "Top shelf", TEAL)

        val file = assertNotNull(LocalSidecars.parseLibrary(marker(mine, LocalSidecars.LIBRARY_FILE).readText()))
        assertEquals("Top shelf", file.name)
        assertEquals(TEAL, file.colour)
        assertNull(file.komga, "not a download")
        val marked = assertIs<Marked.Library>(local.marked(PlatformFile(mine)))
        assertEquals("Top shelf", marked.name)
        assertEquals(TEAL, marked.colour)
        assertFalse(marked.downloaded)
        assertEquals(before, usersFiles(mine), "nothing of the user's changed")
        assertEquals("mine", mine.resolve("notes.txt").readText())
    }

    @Test
    fun aFolderOfLibrariesYouAddKeepsItsNameAndColourInItsFolder() = runBlocking {
        val mine = elsewhere.resolve("Comics").apply { myFolder("Comics/Marvel"); myFolder("Comics/DC") }
        val before = usersFiles(mine)
        val added = assertIs<AddResult.GroupAdded>(local.addGroup(PlatformFile(mine)))

        local.setGroupLook(added.groupId, "Big shelf", TEAL)

        val file = assertNotNull(LocalSidecars.parseFolder(marker(mine, LocalSidecars.GROUP_FILE).readText()))
        assertEquals("Big shelf", file.name)
        assertEquals(TEAL, file.colour)
        val marked = assertIs<Marked.Group>(local.marked(PlatformFile(mine)))
        assertEquals("Big shelf", marked.name)
        assertEquals(TEAL, marked.colour)
        assertEquals(before, usersFiles(mine), "nothing of the user's changed")
    }

    @Test
    fun aServersFolderGivenANewLookStillSaysItIsThatServers() = runBlocking {
        downloaded()
        val folder = copied(serverFolder, "Heather")
        val server = assertIs<Marked.Server>(local.marked(PlatformFile(folder))).folder
        assertIs<AddResult.DownloadsAdded>(local.addDownloads(PlatformFile(folder.parentFile), listOf(server)))
        val group = local.groupOverview().single()

        local.setGroupLook(group.id, "Violet", TEAL)

        val file = assertNotNull(LocalSidecars.parseServer(marker(folder, LocalSidecars.SERVER_FILE).readText()))
        assertEquals("Violet", file.name)
        assertEquals(komga.url, file.url)
        assertFalse(marker(folder, LocalSidecars.GROUP_FILE).exists(), "no second file saying something else")
    }

    @Test
    fun deletingTheLastDownloadLeavesNoFolderFilesBehind() = runBlocking {
        downloaded()
        assertTrue(marker(serverFolder, LocalSidecars.SERVER_FILE).exists())

        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId(volume1.id))

        env.eventually("the download folder is empty again") { env.downloads.list()?.isEmpty() == true }
    }

    @Test
    fun downloadedAgainAfterwardsTheFolderFilesComeBack() = runBlocking {
        downloaded()
        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId(volume1.id))
        env.eventually("the download folder is empty again") { env.downloads.list()?.isEmpty() == true }

        val done = env.offline.downloadService.downloadBook(KomgaBookId(volume1.id)).toList().last()
        // as the download manager does: "downloaded" is what makes the folder files be checked again
        env.offline.bookDownloadEvents.emit(assertIs<DownloadEvent.BookDownloadCompleted>(done))

        env.eventually("the folder files are written again") {
            marker(serverFolder, LocalSidecars.SERVER_FILE).exists() &&
                marker(libraryFolder, LocalSidecars.LIBRARY_FILE).exists() &&
                marker("", LocalSidecars.DOWNLOADS_FILE).exists()
        }
    }

    private companion object {
        const val TEAL = 0xFF2A9D8FL
    }
}
