// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.SwitchingKomgaApi
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * Local libraries are always read from the device as this device's user, next to whatever else the app reads.
 * Here the "other" side is a stand-in Komga library in the same database, read as the signed-in (root) user, so
 * where reading progress lands shows which side served a call.
 */
class LocalRoutingTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val temp: File = createTempDirectory("komalilly-routing").toFile()
    private var lookups = 0

    private val lookup = object : LocalLibraryLookup {
        override suspend fun localLibraryIds() = repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) =
            repos.seriesRepository.find(seriesId)?.libraryId.also { lookups++ }

        override suspend fun libraryOfBook(bookId: KomgaBookId) =
            repos.bookRepository.find(bookId)?.libraryId.also { lookups++ }
    }
    private val api = LocalRoutingApi(env.offline.komgaApi, env.offline.localKomgaApi!!, lookup)

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun cbz(file: File, comicInfo: String? = null) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
            comicInfo?.let {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write(it.toByteArray())
                zip.closeEntry()
            }
        }
    }

    /** Sort & filter on a local series' page, whatever server or downloads are shown. */
    @Test
    fun theTagsAndAuthorsToFilterALocalSeriesByAreItsOwn() = runBlocking {
        val info = "<ComicInfo><Writer>Jeff Smith</Writer><Tags>fantasy</Tags></ComicInfo>"
        for (number in 1..3) cbz(temp.resolve("Comics/Bone/Bone 0$number.cbz"), info)
        val other = "<ComicInfo><Writer>Ann Other</Writer><Tags>crime</Tags></ComicInfo>"
        cbz(temp.resolve("Comics/Else/Else 01.cbz"), other)
        val library = addLocal()
        val series = repos.seriesRepository.findAllByLibraryId(library).single { it.name == "Bone" }

        // each once, though three books have it
        assertEquals(listOf("fantasy"), api.referentialApi.getBookTags(seriesId = series.id))
        assertEquals(listOf("Jeff Smith"), api.referentialApi.getAuthors(seriesId = series.id).content.map { it.name })
        assertEquals(listOf("crime", "fantasy"), api.referentialApi.getBookTags(libraryIds = listOf(library)))
        val downloads = env.offline.komgaApi.referentialApi
        assertEquals(emptyList(), downloads.getBookTags(libraryIds = listOf(KomgaLibraryId("x"))))
    }

    @Test
    fun allAuthorsAreMoreThanOnePageOfThem() = runBlocking {
        val writers = (1..45).joinToString(", ") { "Writer ${it.toString().padStart(2, '0')}" }
        cbz(temp.resolve("Comics/Crowd/Crowd 01.cbz"), "<ComicInfo><Writer>$writers</Writer></ComicInfo>")
        val library = addLocal()
        val series = repos.seriesRepository.findAllByLibraryId(library).single { it.name == "Crowd" }
        val lookups = api.referentialApi

        val all = KomgaPageRequest(unpaged = true)
        assertEquals(45, lookups.getAuthors(seriesId = series.id, pageRequest = all).content.size)
        assertEquals(45, lookups.getAuthors(libraryIds = listOf(library), pageRequest = all).content.size)
        val page = lookups.getAuthors(libraryIds = listOf(library), pageRequest = KomgaPageRequest(size = 10))
        assertEquals(10, page.content.size)
        // a search that doesn't say how many (Browse's filter): all that match, as before
        assertEquals(45, lookups.getAuthors(search = "writer", libraryIds = listOf(library)).content.size)
    }

    /** The server being away keeps no book of this device from opening, with "hide deleted books" on either. */
    @Test
    fun whatAReaderAsksOfALocalBookIsNotAskedOfTheServer() = runBlocking {
        cbz(temp.resolve("Comics/Bone/Bone 02.cbz"))
        cbz(temp.resolve("Comics/Bone/Bone 03.cbz"))
        val library = addLocal()
        // a file that is gone isn't counted, and not taken off a second time
        temp.resolve("Comics/Bone/Bone 03.cbz").delete()
        env.offline.localLibraries!!.rescan(library).join()
        val series = repos.seriesRepository.findAllByLibraryId(library).single()
        val away = LocalRoutingApi(env.offline.komgaApi.withoutServer(), env.offline.localKomgaApi!!, lookup)
        val shown = SwitchingKomgaApi(MutableStateFlow(away), hideDeleted = { true })

        assertEquals(2, shown.seriesApi.getOneSeries(series.id).booksCount)
        val book = repos.bookRepository.findAllDownloaded().first { !it.deleted }
        assertEquals(1, shown.bookApi.getBookPages(shown.bookApi.getOne(book.id).id).size)
        assertTrue(shown.bookApi.isContentLocal(book.id))
    }

    private fun addLocal(): KomgaLibraryId = runBlocking {
        val folder = temp.resolve("Comics")
        cbz(folder.resolve("Bone/Bone 01.cbz"))
        val id = assertIs<AddResult.Added>(env.offline.localLibraries!!.add(PlatformFile(folder), "Comics")).libraryId
        env.eventually("scanned") {
            repos.localLibraryRepository.find(id)?.lastScanDate != null &&
                repos.localLibraryRepository.find(id)?.status == LocalLibraryStatus.READY
        }
        id
    }

    /** A stand-in for a downloaded Komga library: same tables, another server, not a local library. */
    private fun addKomgaLike(): KomgaLibraryId = runBlocking {
        // what starts with the app forgets the list of a server that's signed out: not of this one, half added
        env.offline.savedServers!!.loaded.first { it }
        val server = OfflineMediaServer(OfflineMediaServerId("komga"), "http://komga.example")
        repos.mediaServerRepository.save(server)
        val folder = temp.resolve("Downloads")
        cbz(folder.resolve("Saga/Saga 01.cbz"))
        val row = LocalDevice.newLibrary("Komga comics", folder.path).copy(mediaServerId = server.id)
        repos.libraryRepository.save(row)
        LocalLibraryScanner(
            LocalFolderAccess(), LocalArchiveReader(), null, null, repos.seriesRepository,
            repos.seriesMetadataRepository, repos.bookMetadataAggregationRepository, repos.bookRepository,
            repos.bookMetadataRepository, repos.mediaRepository, repos.thumbnailBookRepository,
            repos.readProgressRepository,
            aggregateSeries = { env.offline.actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
        ).scan(LocalLibrary(row.id, folder.path, Instant.fromEpochMilliseconds(0)))
        row.id
    }

    private fun bookIn(libraryId: KomgaLibraryId) = runBlocking {
        val series = repos.seriesRepository.findAllByLibraryId(libraryId).single()
        repos.bookRepository.findAll(series.id).single().id
    }

    @Test
    fun theLibraryListHasBothKindsOnce() {
        val local = addLocal()
        val komga = addKomgaLike()
        val libraries = runBlocking { api.libraryApi.getLibraries() }
        assertEquals(listOf(komga, local), libraries.map { it.id })
    }

    /** A local library looked through while the server is down used to take the server's libraries off the list. */
    @Test
    fun aServerThatDoesNotAnswerKeepsItsLibrariesInTheList() = runBlocking {
        val local = addLocal()
        val komga = addKomgaLike()
        val all = api.libraryApi.getLibraries()
        var known = all
        val down = object : KomgaApi by env.offline.komgaApi {
            override val libraryApi = object : KomgaLibraryApi by env.offline.komgaApi.libraryApi {
                override suspend fun getLibraries(): List<KomgaLibrary> = throw IOException("refused")
            }
        }
        val remembering = object : LocalLibraryLookup by lookup {
            override suspend fun knownLibraries() = known
        }
        val routed = LocalRoutingApi(down, env.offline.localKomgaApi!!, remembering)

        assertEquals(listOf(komga, local), routed.libraryApi.getLibraries().map { it.id })
        known = emptyList()
        assertEquals(listOf(local), routed.libraryApi.getLibraries().map { it.id }, "nothing known of the server")
    }

    @Test
    fun readingALocalBookIsKeptForThisDevice() {
        val localBook = bookIn(addLocal())
        val komgaBook = bookIn(addKomgaLike())

        runBlocking {
            api.bookApi.markReadProgress(localBook, KomgaBookReadProgressUpdateRequest(page = 1))
            api.bookApi.markReadProgress(komgaBook, KomgaBookReadProgressUpdateRequest(page = 1))
        }

        runBlocking {
            assertNotNull(repos.readProgressRepository.find(localBook, LocalDevice.USER_ID))
            assertNull(repos.readProgressRepository.find(localBook, OfflineUser.ROOT))
            assertNotNull(repos.readProgressRepository.find(komgaBook, OfflineUser.ROOT))
            assertNull(repos.readProgressRepository.find(komgaBook, LocalDevice.USER_ID))
        }
        assertEquals("page", runBlocking { api.bookApi.getPage(localBook, 1) }.decodeToString())
        assertEquals(1, runBlocking { api.bookApi.getOne(localBook) }.readProgress?.page)
    }

    @Test
    fun aListOfALocalLibraryIsReadLocally() {
        val local = addLocal()
        val komga = addKomgaLike()
        val localSeries = runBlocking {
            api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(local) } }, null, null)
        }.content.map { it.name }
        val komgaSeries = runBlocking {
            api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(komga) } }, null, null)
        }.content.map { it.name }
        assertEquals(listOf("Bone"), localSeries)
        assertEquals(listOf("Saga"), komgaSeries)
        val onDeckOrEmpty = runBlocking { api.bookApi.getBooksOnDeck(listOf(local)) }
        assertEquals(0, onDeckOrEmpty.content.count { it.libraryId != local })
    }

    @Test
    fun homeShelvesOfALocalLibraryHoldOnlyItsSeries() {
        val local = addLocal()
        addKomgaLike()
        val added = runBlocking { api.seriesApi.getNewSeries(listOf(local), false, null, null) }
        val updated = runBlocking { api.seriesApi.getUpdatedSeries(listOf(local), false, null, null) }
        assertEquals(listOf("Bone"), added.content.map { it.name })
        // a series only counts as updated once it changes after being added (as in Komga); never the other library's
        assertEquals(emptyList(), updated.content.map { it.name })
    }

    @Test
    fun withoutLocalLibrariesNothingIsLookedUp() {
        val komgaBook = bookIn(addKomgaLike())
        runBlocking {
            api.bookApi.getPage(komgaBook, 1)
            api.bookApi.getOne(komgaBook)
        }
        assertEquals(0, lookups)
    }
}
