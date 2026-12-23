// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.model.OfflineLibrary
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.ScanInterval
import snd.komga.client.library.SeriesCover
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId
import java.io.File
import kotlin.io.path.createTempDirectory
import snd.komelia.offline.local.LocalDevice
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Changing the download location: every downloaded book ends up in the new place under the same folders a
 * download would use, and a book that can't be moved stays readable where it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadsMoverTest {
    private val temp: File = createTempDirectory("komelia-mover-test").toFile()
    private val oldRoot = temp.resolve("old").apply { mkdirs() }
    private val newRoot = temp.resolve("new").apply { mkdirs() }

    private val server = OfflineMediaServer(OfflineMediaServerId("server"), "http://komga.example:25600")
    private val servers = FakeServers().apply { items[server.id] = server }
    private val libraries = FakeLibraries()
    private val series = FakeSeries()
    private val books = FakeBooks()

    private val library = library("Comics", "lib1", server.id).also { libraries.items[it.id] = it }
    private val saga = series("Saga", "ser1", library.id).also { series.items[it.id] = it }

    private val serverFolder = "komga.example_25600"
    private val seriesFolder = "$serverFolder/Comics [lib1]/Saga [ser1]"

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
    }

    private fun mover(scope: kotlinx.coroutines.CoroutineScope) =
        DownloadsMover(libraries, series, books, servers, scope)

    private fun move(): DownloadsMover.Result = runBlocking {
        mover(this).moveAll(PlatformFile(oldRoot), PlatformFile(newRoot))
    }

    /** A downloaded book with its file in the old location. */
    private fun downloadedBook(id: String, fileName: String, content: String = "content of $id"): OfflineBook {
        val file = oldRoot.resolve(seriesFolder).resolve(fileName)
        file.parentFile.mkdirs()
        file.writeText(content)
        return book(id, fileName, PlatformFile(file)).also { books.items[it.id] = it }
    }

    private fun pathOf(id: String): File = books.items.getValue(KomgaBookId(id)).fileDownloadPath.file

    @Test
    fun bookMovesIntoTheSameFoldersADownloadWouldUse() {
        val oldFile = downloadedBook("b1", "Volume 01.cbz").fileDownloadPath.file

        assertEquals(DownloadsMover.Result(moved = 1, failed = 0), move())

        val newFile = newRoot.resolve(seriesFolder).resolve("Volume 01.cbz")
        assertEquals("content of b1", newFile.readText())
        assertEquals(newFile.canonicalPath, pathOf("b1").canonicalPath, "the database must point at the new file")
        assertFalse(oldFile.exists(), "the old copy should be gone")
        assertFalse(oldRoot.resolve(serverFolder).exists(), "emptied folders should be removed")
        assertFalse(File(newFile.path + PARTIAL_DOWNLOAD_SUFFIX).exists())
    }

    /** Android: one folder under two addresses ("home:Comics" is "primary:Documents/Comics"). */
    @Test
    fun movingToTheSameFolderUnderItsOtherAddressKeepsTheBook() {
        val oldFile = downloadedBook("b1", "Volume 01.cbz").fileDownloadPath.file
        val result = runBlocking {
            val onePlace = { key: String -> key.replace(newRoot.path, oldRoot.path) }
            DownloadsMover(libraries, series, books, servers, this, placeOf = onePlace)
                .moveAll(PlatformFile(oldRoot), PlatformFile(newRoot))
        }
        assertEquals(DownloadsMover.Result(moved = 1, failed = 0), result)
        assertTrue(oldFile.exists(), "it is the only copy")
    }

    /** Windows keeps a file that a program has open; elsewhere it can be deleted all the same. */
    @Test
    fun anOldCopyThatStaysIsCounted() {
        if ("windows" !in System.getProperty("os.name").lowercase()) return
        val oldFile = downloadedBook("b1", "Volume 01.cbz").fileDownloadPath.file
        val result = oldFile.inputStream().use { move() }
        assertEquals(DownloadsMover.Result(moved = 1, failed = 0, oldLeft = 1), result)
        assertEquals("content of b1", pathOf("b1").readText())
        assertTrue(oldFile.exists())
    }

    @Test
    fun sameNamedSeriesStayApart() {
        val twin = series("Saga", "ser2", library.id).also { series.items[it.id] = it }
        downloadedBook("b1", "Volume 01.cbz", "first Saga")
        val twinFile = oldRoot.resolve("$serverFolder/Comics [lib1]/Saga [ser2]/Volume 01.cbz")
        twinFile.parentFile.mkdirs()
        twinFile.writeText("second Saga")
        books.items[KomgaBookId("b2")] = book("b2", "Volume 01.cbz", PlatformFile(twinFile), twin.id)

        assertEquals(DownloadsMover.Result(moved = 2, failed = 0), move())
        assertEquals("first Saga", pathOf("b1").readText())
        assertEquals("second Saga", pathOf("b2").readText())
    }

    @Test
    fun onlyDownloadedFilesAreMoved() {
        downloadedBook("b1", "Volume 01.cbz")
        val metadataOnly = book("b2", "Volume 02.cbz", OfflineBook.metadataOnlyPath()).copy(fileDownloaded = false)
        books.items[metadataOnly.id] = metadataOnly
        val deleted = downloadedBook("b3", "Volume 03.cbz").copy(deleted = true)
        books.items[deleted.id] = deleted

        assertEquals(DownloadsMover.Result(moved = 1, failed = 0), move())
        assertEquals(metadataOnly, books.items[metadataOnly.id])
        assertEquals(deleted, books.items[deleted.id])
        assertTrue(deleted.fileDownloadPath.file.exists())
    }

    @Test
    fun localLibraryBooksAreNeverMoved() {
        val folder = temp.resolve("My Comics").apply { mkdirs() }
        val local = LocalDevice.newLibrary("My Comics", folder.path).also { libraries.items[it.id] = it }
        val localSeries = series("Bone", "ser9", local.id).also { series.items[it.id] = it }
        val file = folder.resolve("Bone").resolve("Bone 01.cbz")
        file.parentFile.mkdirs()
        file.writeText("my own file")
        val book = book("b9", "Bone 01.cbz", PlatformFile(file), localSeries.id).also { books.items[it.id] = it }

        assertEquals(DownloadsMover.Result(moved = 0, failed = 0), move())
        assertEquals("my own file", file.readText())
        assertEquals(book, books.items[book.id])
    }

    @Test
    fun bookAlreadyInTheNewLocationIsLeftAlone() {
        val file = newRoot.resolve(seriesFolder).resolve("Volume 01.cbz")
        file.parentFile.mkdirs()
        file.writeText("already here")
        books.items[KomgaBookId("b1")] = book("b1", "Volume 01.cbz", PlatformFile(file))

        assertEquals(DownloadsMover.Result(moved = 0, failed = 0), move())
        assertEquals("already here", file.readText())
    }

    @Test
    fun aFolderWhoseNameStartsLikeTheNewOneStillMoves() {
        // the new folder is "Komelia", the old one "Komelia2": a text-prefix check took the old books for moved
        val newPlace = temp.resolve("Komelia").apply { mkdirs() }
        val oldPlace = temp.resolve("Komelia2")
        val oldFile = oldPlace.resolve(seriesFolder).resolve("Volume 01.cbz")
        oldFile.parentFile.mkdirs()
        oldFile.writeText("content of b1")
        books.items[KomgaBookId("b1")] = book("b1", "Volume 01.cbz", PlatformFile(oldFile))

        val result = runBlocking { mover(this).moveAll(PlatformFile(oldPlace), PlatformFile(newPlace)) }

        assertEquals(DownloadsMover.Result(moved = 1, failed = 0), result)
        assertEquals("content of b1", newPlace.resolve(seriesFolder).resolve("Volume 01.cbz").readText())
    }

    @Test
    fun movingAgainHasNothingLeftToDo() {
        downloadedBook("b1", "Volume 01.cbz")
        move()
        assertEquals(DownloadsMover.Result(moved = 0, failed = 0), move())
        assertEquals("content of b1", pathOf("b1").readText())
    }

    @Test
    fun bookThatCannotBeMovedStaysWhereItWasAndTheRestStillMove() {
        val lost = downloadedBook("b1", "Volume 01.cbz")
        lost.fileDownloadPath.file.delete() // its file vanished: reading it fails
        downloadedBook("b2", "Volume 02.cbz")

        assertEquals(DownloadsMover.Result(moved = 1, failed = 1), move())

        assertEquals(lost, books.items[lost.id], "a failed book must keep its old path")
        val newFolder = newRoot.resolve(seriesFolder)
        assertEquals(listOf("Volume 02.cbz"), newFolder.list()?.toList(), "no partial file may be left behind")
        assertEquals("content of b2", pathOf("b2").readText())
    }

    @Test
    fun existingFileInTheNewLocationSurvivesAFailedMove() {
        val lost = downloadedBook("b1", "Volume 01.cbz")
        lost.fileDownloadPath.file.delete()
        val existing = newRoot.resolve(seriesFolder).resolve("Volume 01.cbz")
        existing.parentFile.mkdirs()
        existing.writeText("older copy")

        assertEquals(DownloadsMover.Result(moved = 0, failed = 1), move())
        assertEquals("older copy", existing.readText())
    }

    @Test
    fun libraryOfAForgottenServerIsSkipped() {
        downloadedBook("b1", "Volume 01.cbz")
        servers.items.clear()

        assertEquals(DownloadsMover.Result(moved = 0, failed = 0), move())
        assertTrue(pathOf("b1").exists())
    }

    @Test
    fun progressCountsEveryBookAndEndsFinished() = runTest {
        downloadedBook("b1", "Volume 01.cbz")
        downloadedBook("b2", "Volume 02.cbz").fileDownloadPath.file.delete()
        val mover = mover(this)
        assertNull(mover.progress.value)

        val seen = mutableListOf<Pair<Int, Int>>()
        mover.moveAll(PlatformFile(oldRoot), PlatformFile(newRoot)) { done, total -> seen += done to total }
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), seen)
    }

    @Test
    fun backgroundMoveReportsItsResult() = runTest {
        downloadedBook("b1", "Volume 01.cbz")
        downloadedBook("b2", "Volume 02.cbz").fileDownloadPath.file.delete()
        val mover = mover(this)

        mover.start(PlatformFile(oldRoot), PlatformFile(newRoot))
        assertEquals(DownloadsMover.Progress(0, 0, finished = false), mover.progress.value)
        advanceUntilIdle()
        assertEquals(DownloadsMover.Progress(done = 1, total = 2, finished = true, failed = 1), mover.progress.value)
    }

    @Test
    fun whenTheLocationChangesAgainDuringAMoveTheBooksGoOn() = runTest {
        downloadedBook("b1", "Volume 01.cbz")
        val last = temp.resolve("last").apply { mkdirs() }
        val mover = mover(this)
        mover.start(PlatformFile(oldRoot), PlatformFile(newRoot))
        mover.start(PlatformFile(newRoot), PlatformFile(last))
        testScheduler.advanceUntilIdle()
        assertEquals(last.resolve(seriesFolder).resolve("Volume 01.cbz"), pathOf("b1"))
        assertEquals(1, temp.walk().filter { it.name == "Volume 01.cbz" }.count())
    }

    @Test
    fun serverFolderNameComesFromTheAddress() {
        assertEquals("komga.example", serverDirectoryName("https://komga.example"))
        assertEquals("komga.example_25600", serverDirectoryName("http://komga.example:25600"))
        assertEquals("komga.example_8443_komga", serverDirectoryName("https://komga.example:8443/komga"))
        assertEquals("Saga [ser1]", uniqueDirectoryName("Saga", "ser1"))
    }

    private fun book(
        id: String,
        fileName: String,
        file: PlatformFile,
        seriesId: KomgaSeriesId = saga.id,
    ) = OfflineBook(
        id = KomgaBookId(id),
        seriesId = seriesId,
        libraryId = library.id,
        name = fileName.substringBeforeLast('.'),
        number = 1,
        deleted = false,
        fileHash = "",
        oneshot = false,
        url = "/comics/Saga/$fileName",
        size = "1 MB",
        sizeBytes = 1,
        created = epoch,
        lastModified = epoch,
        remoteFileLastModified = epoch,
        localFileLastModified = epoch,
        remoteUnavailable = false,
        fileDownloadPath = file,
    )
}

private val epoch = Instant.fromEpochMilliseconds(0)

private fun series(name: String, id: String, libraryId: KomgaLibraryId) = OfflineSeries(
    id = KomgaSeriesId(id),
    libraryId = libraryId,
    name = name,
    url = "/comics/$name",
    oneshot = false,
    bookCount = 1,
    deleted = false,
    created = epoch,
    lastModified = epoch,
    fileLastModified = epoch,
)

private fun library(name: String, id: String, serverId: OfflineMediaServerId) = OfflineLibrary(
    id = KomgaLibraryId(id),
    mediaServerId = serverId,
    name = name,
    root = "/comics",
    importComicInfoBook = false,
    importComicInfoSeries = false,
    importComicInfoCollection = false,
    importComicInfoReadList = false,
    importComicInfoSeriesAppendVolume = false,
    importEpubBook = false,
    importEpubSeries = false,
    importMylarSeries = false,
    importLocalArtwork = false,
    importBarcodeIsbn = false,
    scanForceModifiedTime = false,
    scanInterval = ScanInterval.entries.first(),
    scanOnStartup = false,
    scanCbx = true,
    scanPdf = true,
    scanEpub = true,
    scanDirectoryExclusions = emptyList(),
    repairExtensions = false,
    convertToCbz = false,
    emptyTrashAfterScan = false,
    seriesCover = SeriesCover.entries.first(),
    hashFiles = false,
    hashPages = false,
    hashKoreader = false,
    analyzeDimensions = false,
    oneshotsDirectory = null,
    unavailable = false,
)

private fun unused(): Nothing = error("not used by DownloadsMover")

private class FakeServers : OfflineMediaServerRepository {
    val items = mutableMapOf<OfflineMediaServerId, OfflineMediaServer>()
    override suspend fun find(id: OfflineMediaServerId) = items[id]
    override suspend fun save(server: OfflineMediaServer) = unused()
    override suspend fun get(id: OfflineMediaServerId): OfflineMediaServer = unused()
    override suspend fun findAll(): List<OfflineMediaServer> = unused()
    override suspend fun findByUrl(url: String): OfflineMediaServer? = unused()
    override suspend fun findByUserId(userId: KomgaUserId): OfflineMediaServer? = unused()
    override suspend fun delete(id: OfflineMediaServerId) = unused()
    override suspend fun setDataSyncDate(id: OfflineMediaServerId, date: kotlin.time.Instant) = unused()
    override suspend fun setReadProgressSyncDate(id: OfflineMediaServerId, date: kotlin.time.Instant) = unused()
    override suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?) = unused()
    override suspend fun setPlainHttpAllowed(id: OfflineMediaServerId, allowed: Boolean) = unused()
    override suspend fun setSignIn(
        id: OfflineMediaServerId,
        username: String?,
        signedIn: Boolean,
        lastUsedDate: kotlin.time.Instant?
    ) = unused()
}

private class FakeLibraries : OfflineLibraryRepository {
    val items = mutableMapOf<KomgaLibraryId, OfflineLibrary>()
    override suspend fun findAll() = items.values.toList()
    override suspend fun save(library: OfflineLibrary) = unused()
    override suspend fun get(id: KomgaLibraryId): OfflineLibrary = unused()
    override suspend fun find(id: KomgaLibraryId): OfflineLibrary? = unused()
    override suspend fun findAllByMediaServer(mediaServerId: OfflineMediaServerId): List<OfflineLibrary> = unused()
    override suspend fun delete(id: KomgaLibraryId) = unused()
}

private class FakeSeries : OfflineSeriesRepository {
    val items = mutableMapOf<KomgaSeriesId, OfflineSeries>()
    override suspend fun findAllByLibraryId(libraryId: KomgaLibraryId) = items.values.filter {
        it.libraryId == libraryId
    }
    override suspend fun save(series: OfflineSeries) = unused()
    override suspend fun get(id: KomgaSeriesId): OfflineSeries = unused()
    override suspend fun find(id: KomgaSeriesId): OfflineSeries? = unused()
    override suspend fun delete(id: KomgaSeriesId) = unused()
    override suspend fun delete(seriesids: List<KomgaSeriesId>) = unused()
}

private class FakeBooks : OfflineBookRepository {
    val items = mutableMapOf<KomgaBookId, OfflineBook>()
    override suspend fun saveFileHash(book: OfflineBook, hash: String) = false
    override suspend fun save(book: OfflineBook) {
        items[book.id] = book
    }

    override suspend fun findAll(id: KomgaSeriesId) = items.values.filter { it.seriesId == id }
    override suspend fun findAllDownloaded() = items.values.filter { it.fileDownloaded && !it.deleted }
    override suspend fun findLibrariesWithDownloads() = findAllDownloaded().map { it.libraryId }.toSet()
    override suspend fun countDownloadedBySeries(exceptLibraries: Collection<KomgaLibraryId>) =
        findAllDownloaded().filter { it.libraryId !in exceptLibraries }.groupingBy { it.seriesId }.eachCount()
    override suspend fun find(id: KomgaBookId): OfflineBook? = unused()
    override suspend fun exists(id: KomgaBookId): Boolean = unused()
    override suspend fun findIn(ids: Collection<KomgaBookId>): List<OfflineBook> = unused()
    override suspend fun findFirstIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId? = unused()
    override suspend fun findLastIdInSeriesOrNull(seriesId: KomgaSeriesId): KomgaBookId? = unused()
    override suspend fun findFirstUnreadIdInSeriesOrNull(seriesId: KomgaSeriesId, userId: KomgaUserId): KomgaBookId? =
        unused()

    override suspend fun findAllBySeriesIds(seriesIds: List<KomgaSeriesId>): List<OfflineBook> = unused()
    override suspend fun findAllIdsBySeriesId(seriesId: KomgaSeriesId): List<KomgaBookId> = unused()
    override suspend fun findAllIdsByLibraryId(libraryId: KomgaLibraryId): List<KomgaBookId> = unused()
    override suspend fun get(id: KomgaBookId): OfflineBook = unused()
    override suspend fun findAllNotDeleted(id: KomgaSeriesId): List<OfflineBook> = unused()
    override suspend fun delete(id: KomgaBookId) = unused()
    override suspend fun delete(ids: Collection<KomgaBookId>) = unused()
}
