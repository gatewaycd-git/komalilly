// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Keeping the Komga copy current (Part B, step 15): once the copy is made, each sync fetches only what Komga changed
 * since the last one, newest first, and stops at the first item older than that.
 */
class KomgaCopyCatchUpTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val bone = komga.series("ser2", comics, "Bone")
    private val saga1 = komga.book("b1", saga, 1)
    private val saga2 = komga.book("b2", saga, 2)
    private val bone1 = komga.book("b3", bone, 1)

    /** A date after the copy was made, as Komga would stamp a change made now. */
    private val now get() = Clock.System.now().toString()

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun user() = env.clients.userClient().getMe()
    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))
    private suspend fun title(book: FakeKomga.Book) = repos.bookMetadataRepository.get(KomgaBookId(book.id)).title

    /** The copy made, and the requests after it only. */
    private suspend fun copyMade() {
        sync.syncIfNeeded(user())
        komga.requests.clear()
    }

    @Test
    fun newSeriesAndBooksAreAdded() = runBlocking<Unit> {
        copyMade()
        val akira = komga.series("ser3", comics, "Akira").apply { lastModified = now }
        val akira1 = komga.book("b4", akira, 1).apply { lastModified = now }
        val saga3 = komga.book("b5", saga, 3).apply { lastModified = now }

        sync.syncIfNeeded(user())

        assertNotNull(repos.seriesRepository.find(KomgaSeriesId(akira.id)))
        assertNotNull(stored(akira1))
        assertNotNull(stored(saga3))
        val single = Regex("GET /api/v1/(books|series)/.+")
        assertEquals(emptyList(), komga.requests.filter { it.matches(single) }, "no request per series or book")
    }

    @Test
    fun changedBooksAreUpdatedAndOthersLeftAlone() = runBlocking<Unit> {
        copyMade()
        saga1.title = "Saga: Chapter One"
        saga1.lastModified = now
        // Komga doesn't move a book's date when only its metadata is edited: the catch-up can't see this one
        bone1.title = "Bone: edited"

        sync.syncIfNeeded(user())

        assertEquals("Saga: Chapter One", title(saga1))
        assertEquals("Volume 1", title(bone1), "left for live events and the daily check")
    }

    @Test
    fun readingProgressMadeElsewhereComesIn() = runBlocking<Unit> {
        copyMade()
        saga2.pageRead = 2
        saga2.progressModified = now

        sync.syncIfNeeded(user())

        val progress = assertNotNull(repos.readProgressRepository.find(KomgaBookId(saga2.id), user().id))
        assertEquals(2, progress.page)
    }

    @Test
    fun aDownloadedBookGetsNewerProgressAndStaysDownloaded() = runBlocking<Unit> {
        val download = env.offline.downloadService.downloadBook(KomgaBookId(saga1.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(download)
        copyMade()
        saga1.pageRead = 3
        saga1.progressModified = now

        sync.syncIfNeeded(user())

        assertEquals(3, repos.readProgressRepository.find(KomgaBookId(saga1.id), user().id)?.page)
        assertTrue(assertNotNull(stored(saga1)).fileDownloaded)
    }

    @Test
    fun aBookWhoseSeriesWasMissedBringsItsSeries() = runBlocking<Unit> {
        copyMade()
        // added while Komga was still scanning: the series' date is older than the last catch-up
        val akira = komga.series("ser3", comics, "Akira")
        val akira1 = komga.book("b4", akira, 1).apply { lastModified = now }

        sync.syncIfNeeded(user())

        assertNotNull(repos.seriesRepository.find(KomgaSeriesId(akira.id)))
        assertNotNull(stored(akira1))
    }

    @Test
    fun readingStopsAtTheFirstOlderItem() = runBlocking<Unit> {
        repeat(300) { komga.book("x$it", bone, 10 + it, pageCount = 1) }
        copyMade()
        repeat(150) { komga.books.getValue("x$it").lastModified = now }

        sync.syncIfNeeded(user())

        // 150 changed books in pages of 100: two pages for the changes; the progress list's newest says it needs none
        val lists = komga.requestsWithQuery.filter { it.startsWith("POST /api/v1/books/list") }
        assertEquals(2, lists.count { "size=100" in it }, "$lists")
        assertEquals(2, lists.count { "size=1&" in it || it.endsWith("size=1") }, "$lists")
    }

    @Test
    fun whenNothingChangedOnlyTheNewestItemsAreAskedFor() = runBlocking<Unit> {
        repeat(300) { komga.book("x$it", bone, 10 + it, pageCount = 1) }
        copyMade()
        komga.requestsWithQuery.clear()

        sync.syncIfNeeded(user())

        val lists = komga.requestsWithQuery.filter { "/list" in it }
        assertEquals(3, lists.size, "series, books, reading progress: $lists")
        assertTrue(lists.none { "size=100" in it }, "$lists")
    }

    @Test
    fun theLastCatchUpDateMoves() = runBlocking<Unit> {
        copyMade()
        val server = assertNotNull(repos.libraryRepository.find(snd.komga.client.library.KomgaLibraryId(comics.id)))
            .mediaServerId
        val first = assertNotNull(repos.komgaCopyStateRepository.find(server)?.catchUpDate)

        sync.syncIfNeeded(user())

        val second = assertNotNull(repos.komgaCopyStateRepository.find(server)?.catchUpDate)
        assertTrue(second > first)
        assertTrue(second < Clock.System.now() + 1.days)
    }

    @Test
    fun nothingIsFetchedWithTheSwitchOff() = runBlocking<Unit> {
        copyMade()
        repos.offlineSettingsRepository.putKomgaCopyEnabled(false)
        val akira = komga.series("ser3", comics, "Akira").apply { lastModified = now }
        komga.book("b4", akira, 1).apply { lastModified = now }

        sync.syncIfNeeded(user())

        assertNull(repos.seriesRepository.find(KomgaSeriesId(akira.id)))
        assertEquals(listOf("GET /api/v2/users/me"), komga.requests.toList())
    }
}
