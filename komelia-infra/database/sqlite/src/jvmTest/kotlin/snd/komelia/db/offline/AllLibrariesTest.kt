// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * "All libraries" read from the device (Part B, step 18): with local libraries and the Komga copy kept, lists across
 * libraries come from the device, Komga's series and books (every one, downloaded or not) and local ones in one
 * sorted, paged list with each side's reading progress. Here [current] (what the app would otherwise ask) is the
 * downloads-only offline API, so a list that went there shows no Komga books at all.
 */
class AllLibrariesTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)
    private val temp: File = createTempDirectory("komalilly-all-libraries").toFile()

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val bone = komga.series("ser2", comics, "Bone")
    private val saga1 = komga.book("b1", saga, 1).apply { pageRead = 2 }
    private val saga2 = komga.book("b2", saga, 2)
    private val bone1 = komga.book("b3", bone, 1)

    private val lookup = object : LocalLibraryLookup {
        override suspend fun localLibraryIds() = repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) = repos.seriesRepository.find(seriesId)?.libraryId
        override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
        override suspend fun allLibrariesFromDevice() = sync.hasCopy()
    }
    private val current = env.offline.komgaApi
    private val api = LocalRoutingApi(current, env.offline.localKomgaApi!!, lookup, env.offline.copyKomgaApi)

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            for (page in 1..3) {
                zip.putNextEntry(ZipEntry("$page.png"))
                zip.write("page $page".toByteArray())
                zip.closeEntry()
            }
        }
    }

    /** Signed in to Komga, with the copy made. */
    private suspend fun copyMade() {
        val user = env.clients.userClient().getMe()
        sync.syncIfNeeded(user)
        repos.offlineSettingsRepository.putUserId(user.id)
        // signed in: the copy is read as this account (several servers: not the one last used offline)
        env.onlineUser.value = user
    }

    /** A local library holding the series "Akira" (one book). */
    private suspend fun addLocal(): KomgaLibraryId {
        val folder = temp.resolve("Manga")
        cbz(folder.resolve("Akira/Akira 01.cbz"))
        val result = env.offline.localLibraries!!.add(PlatformFile(folder), "Manga")
        val id = (result as AddResult.Added).libraryId
        env.eventually("scanned") {
            val library = repos.localLibraryRepository.find(id)
            library?.lastScanDate != null && library.status == LocalLibraryStatus.READY
        }
        return id
    }

    private val byTitle = KomgaPageRequest(sort = KomgaSort.KomgaSeriesSort.byTitleAsc(), unpaged = true)
    private suspend fun allSeries() =
        api.seriesApi.getSeriesList(KomgaSeriesSearch(null, null), byTitle).content.map { it.metadata.title }

    private suspend fun allBooks(search: KomgaBookSearch = KomgaBookSearch(null, null)) =
        api.bookApi.getBookList(search, KomgaPageRequest(unpaged = true)).content

    @Test
    fun komgaAndLocalSeriesAreOneSortedList() = runBlocking<Unit> {
        copyMade()
        addLocal()

        assertEquals(listOf("Akira", "Bone", "Saga"), allSeries())
    }

    @Test
    fun titlesSortIgnoringCaseAsOnKomga() = runBlocking<Unit> {
        komga.book("b9", komga.series("ser9", comics, "ALPHA"), 1)
        copyMade()
        addLocal()

        assertEquals(listOf("Akira", "ALPHA", "Bone", "Saga"), allSeries())
    }

    @Test
    fun everyBookIsListedDownloadedOrNot() = runBlocking<Unit> {
        copyMade()
        addLocal()

        val titles = allBooks().map { it.metadata.title }.toSet()
        assertEquals(setOf("Volume 1", "Volume 2", "Akira 01"), titles, "Komga's three (two alike) and the local one")
        assertEquals(4, allBooks().size)
    }

    @Test
    fun booksAreFoundByTheirOwnTitleOrTheirSeries() = runBlocking<Unit> {
        saga2.title = "The War for Phang"
        copyMade()
        addLocal()

        val byBook = allBooks(KomgaBookSearch(null, "phang")).map { it.metadata.title }
        assertEquals(listOf("The War for Phang"), byBook, "by the book's title, ignoring case")
        val bySeries = allBooks(KomgaBookSearch(null, "akira")).map { it.metadata.title }
        assertEquals(listOf("Akira 01"), bySeries, "by its series' title")
    }

    @Test
    fun browseBooksListsBothToo() = runBlocking<Unit> {
        copyMade()
        addLocal()

        // Browse > Books asks for the books that can be read here: online, every one
        val books = api.bookApi.getDownloadedBookList(KomgaBookSearch(null, null), KomgaPageRequest(unpaged = true))
        assertEquals(4, books.content.size)
        assertTrue(books.content.any { it.metadata.title == "Akira 01" })
    }

    @Test
    fun aListIsPagedAcrossBoth() = runBlocking<Unit> {
        copyMade()
        addLocal()

        val sort = KomgaSort.KomgaSeriesSort.byTitleAsc()
        val pages = (0..1).map { index ->
            api.seriesApi.getSeriesList(KomgaSeriesSearch(null, null), KomgaPageRequest(index, 2, sort = sort))
        }
        assertEquals(listOf("Akira", "Bone"), pages[0].content.map { it.metadata.title })
        assertEquals(listOf("Saga"), pages[1].content.map { it.metadata.title })
        assertEquals(3, pages[0].totalElements)
    }

    @Test
    fun eachSideKeepsItsOwnReadingProgress() = runBlocking<Unit> {
        copyMade()
        val local = addLocal()
        val localBook = repos.bookRepository.findAll(repos.seriesRepository.findAllByLibraryId(local).single().id)
            .single().id
        api.bookApi.markReadProgress(localBook, KomgaBookReadProgressUpdateRequest(page = 1))

        val inProgress = allBooks(
            KomgaBookSearch(allOfBooks { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } }.toBookCondition())
        )
        assertEquals(setOf(KomgaBookId(saga1.id), localBook), inProgress.map { it.id }.toSet())
    }

    @Test
    fun aListOfKomgaLibrariesOnlyStillGoesToKomga() = runBlocking<Unit> {
        copyMade()
        addLocal()

        val search = KomgaBookSearch(allOfBooks { library { isEqualTo(KomgaLibraryId(comics.id)) } }.toBookCondition())
        assertEquals(emptyList(), allBooks(search), "the downloads-only stand-in for Komga answered")
    }

    @Test
    fun readListsStayOnKomga() = runBlocking<Unit> {
        copyMade()
        addLocal()

        val search = KomgaBookSearch(allOfBooks { readList { isEqualTo(KomgaReadListId("rl1")) } }.toBookCondition())
        // the downloads-only stand-in answered (it has no read lists): none of Komga's books
        assertEquals(emptyList(), allBooks(search).filter { it.libraryId.value == comics.id })
    }

    @Test
    fun withoutLocalLibrariesKomgaIsAskedAsBefore() = runBlocking<Unit> {
        copyMade()

        assertEquals(emptyList(), allBooks())
    }

    @Test
    fun withTheCopySwitchedOffKomgaIsAsked() = runBlocking<Unit> {
        copyMade()
        addLocal()
        repos.offlineSettingsRepository.putKomgaCopyEnabled(false)

        assertEquals(emptyList(), allBooks().filter { it.libraryId.value == comics.id })
    }

    @Test
    fun localLibrariesOnlyAreStillReadLocally() = runBlocking<Unit> {
        copyMade()
        val local = addLocal()

        val series = api.seriesApi.getSeriesList(
            KomgaSeriesSearch(allOfSeries { library { isEqualTo(local) } }.toSeriesCondition(), null), byTitle
        )
        assertEquals(listOf("Akira"), series.content.map { it.metadata.title })
    }

    @Test
    fun aChangeToTheCopyTellsTheScreens() = runBlocking<Unit> {
        copyMade()
        addLocal()
        saga2.title = "Saga: Chapter Two"
        saga2.lastModified = Clock.System.now().toString()
        val announced = async(start = CoroutineStart.UNDISPATCHED) {
            // the local library's scan announces its own series too, sometimes only now
            env.offline.komgaEvents.filterIsInstance<KomgaEvent.SeriesChanged>().first { it.seriesId.value == saga.id }
        }

        sync.syncIfNeeded(env.clients.userClient().getMe())

        val event = withTimeout(5.seconds) { announced.await() }
        assertEquals(KomgaSeriesId(saga.id), event.seriesId)
        assertTrue(allBooks().any { it.metadata.title == "Saga: Chapter Two" })
    }
}
