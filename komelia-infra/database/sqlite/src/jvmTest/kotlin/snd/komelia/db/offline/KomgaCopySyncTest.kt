// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesSearch
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Making the Komga copy (Part B, step 14) against a fake Komga over HTTP: every library, series and book the user
 * can see, as details only, read a page at a time, without a request per series or book.
 */
class KomgaCopySyncTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)

    private val comics = komga.library("lib1", "Comics")
    private val manga = komga.library("lib2", "Manga")
    private val saga = komga.series("ser1", comics, "Saga")
    private val bone = komga.series("ser2", comics, "Bone")
    private val akira = komga.series("ser3", manga, "Akira")
    private val saga1 = komga.book("b1", saga, 1)
    private val saga2 = komga.book("b2", saga, 2).apply { pageRead = 4 }
    private val bone1 = komga.book("b3", bone, 1)
    private val akira1 = komga.book("b4", akira, 1)
    private val akira2 = komga.book("b5", akira, 2)

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun user() = env.clients.userClient().getMe()

    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))

    @Test
    fun everySeriesAndBookIsCopiedAsDetailsOnly() = runBlocking<Unit> {
        sync.syncIfNeeded(user())

        assertNotNull(repos.libraryRepository.find(KomgaLibraryId(manga.id)))
        val comicsSeries = repos.seriesRepository.findAllByLibraryId(KomgaLibraryId(comics.id))
        assertEquals(setOf("Saga", "Bone"), comicsSeries.map { it.name }.toSet())
        for (book in listOf(saga1, saga2, bone1, akira1, akira2)) {
            val copied = assertNotNull(stored(book), "${book.id} is copied")
            assertFalse(copied.fileDownloaded)
            assertEquals(book.title, repos.bookMetadataRepository.get(copied.id).title)
            assertEquals(3, repos.mediaRepository.get(copied.id).pageCount, "the page count, without the page list")
        }
        val progress = assertNotNull(repos.readProgressRepository.find(KomgaBookId(saga2.id), user().id))
        assertEquals(4, progress.page)

        // the whole library a page at a time: no cover, page list or single book or series asked for
        val single = Regex("GET /api/v1/(books|series)/.+")
        val perItem = komga.requests.filter { "/thumbnails" in it || "/pages" in it || it.matches(single) }
        assertEquals(emptyList(), perItem)
        val server = assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id))).mediaServerId
        assertNotNull(repos.komgaCopyStateRepository.find(server)?.fullSyncDate)
    }

    @Test
    fun seriesAndBooksAreReadAPageAtATime() = runBlocking<Unit> {
        repeat(600) { komga.book("x$it", bone, 10 + it, pageCount = 1) }

        sync.syncIfNeeded(user())

        assertEquals(601, repos.bookRepository.findAll(KomgaSeriesId(bone.id)).size)
        val bookPages = komga.requests.count { it == "POST /api/v1/books/list" }
        assertEquals(2, bookPages, "605 books in pages of 500")
    }

    /** Runs [scan] once, just before Komga answers the first page of [list] (books or series). */
    private fun whileListing(list: String, scan: () -> Unit) {
        var done = false
        komga.beforeListPage = { path, _ ->
            if (!done && list in path) {
                done = true
                scan()
            }
        }
    }

    /** Its books came with the list of books, and the database refused them: the whole copy ended in an error. */
    @Test
    fun aSeriesKomgaFindsMeanwhileIsCopiedToo() = runBlocking<Unit> {
        whileListing("books") {
            komga.book("late1", komga.series("late", comics, "Late"), 1)
            komga.book("late2", komga.series("later", komga.library("lib3", "New"), "Later"), 1)
        }

        sync.syncIfNeeded(user())

        for (book in listOf("late1", "late2", "b5")) assertNotNull(repos.bookRepository.find(KomgaBookId(book)), book)
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId("lib3")))
    }

    @Test
    fun aLibraryKomgaFindsMeanwhileIsCopiedToo() = runBlocking<Unit> {
        whileListing("series") { komga.book("late1", komga.series("late", komga.library("lib3", "New"), "Late"), 1) }

        sync.syncIfNeeded(user())

        assertNotNull(repos.bookRepository.find(KomgaBookId("late1")))
        assertNotNull(stored(akira2))
    }

    @Test
    fun whatIsGoneAgainIsLeftOut() = runBlocking<Unit> {
        whileListing("books") {
            komga.book("late1", komga.series("late", comics, "Late"), 1)
            komga.failWith = { path -> if (path == "/api/v1/series/late") 404 else null }
        }

        sync.syncIfNeeded(user())

        assertNull(repos.bookRepository.find(KomgaBookId("late1")))
        assertNotNull(stored(akira2), "the rest is copied")
    }

    @Test
    fun theCopyIsMadeOnce() = runBlocking<Unit> {
        sync.syncIfNeeded(user())
        val user = user()
        val before = komga.requests.size

        sync.syncIfNeeded(user)

        // nothing changed: a catch-up, one page of each list, not the whole library again
        assertEquals(
            listOf(
                "GET /api/v1/libraries", "POST /api/v1/series/list",
                "POST /api/v1/books/list", "POST /api/v1/books/list",
            ),
            komga.requests.drop(before),
        )
    }

    @Test
    fun downloadsAreLeftAsTheyAre() = runBlocking<Unit> {
        val result = env.offline.downloadService.downloadBook(KomgaBookId(saga1.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)

        sync.syncIfNeeded(user())

        val book = assertNotNull(stored(saga1))
        assertTrue(book.fileDownloaded)
        assertEquals(3, repos.mediaRepository.get(book.id).pages.size, "its page list stays")
    }

    @Test
    fun nothingIsCopiedWithTheSwitchOff() = runBlocking<Unit> {
        repos.offlineSettingsRepository.putKomgaCopyEnabled(false)

        sync.syncIfNeeded(user())

        assertNull(stored(akira1))
    }

    @Test
    fun offlineEverySeriesIsListed() = runBlocking<Unit> {
        sync.syncIfNeeded(user())

        val series = env.offline.komgaApi.seriesApi.getSeriesList(
            KomgaSeriesSearch(null, null),
            KomgaPageRequest(unpaged = true),
        )
        assertEquals(setOf("Saga", "Bone", "Akira"), series.content.map { it.metadata.title }.toSet())
    }
}
