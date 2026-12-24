// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.komgacopy.KomgaCopyState
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.user.KomgaUserId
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
 * The Komga copy's daily check (Part B, step 17): once a day the whole list is read again, refreshing every detail,
 * and what Komga no longer has leaves the copy, never a download.
 */
class KomgaCopyCheckTest {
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
    private val saga2 = komga.book("b2", saga, 2)
    private val bone1 = komga.book("b3", bone, 1)
    private val akira1 = komga.book("b4", akira, 1)

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private val userId = KomgaUserId(FakeKomga.USER_ID)
    private suspend fun user() = env.clients.userClient().getMe()
    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))
    private suspend fun storedSeries(series: FakeKomga.Series) = repos.seriesRepository.find(KomgaSeriesId(series.id))
    private suspend fun state(): KomgaCopyState {
        val server = assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id))).mediaServerId
        return assertNotNull(repos.komgaCopyStateRepository.find(server))
    }

    /** The copy made, with its last check [ago]. */
    private suspend fun copyMade(ago: kotlin.time.Duration = 2.days) {
        sync.syncIfNeeded(user())
        val state = state()
        repos.komgaCopyStateRepository.save(state.copy(existenceCheckDate = Clock.System.now() - ago))
        komga.requests.clear()
        komga.requestsWithQuery.clear()
    }

    private fun fullReads() =
        komga.requestsWithQuery.count { it.startsWith("POST /api/v1/books/list") && "sort" !in it }

    @Test
    fun aLibraryWithNoExclusionsReadsBackWithNone() = runBlocking<Unit> {
        copyMade()

        val stored = assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id)))
        assertEquals(emptyList(), stored.scanDirectoryExclusions, "an empty list, not one missing value")
    }

    @Test
    fun theCheckRunsOnceADay() = runBlocking<Unit> {
        copyMade(ago = 1.days / 2)
        sync.syncIfNeeded(user())
        assertEquals(0, fullReads(), "checked half a day ago: a catch-up only")

        copyMade(ago = 2.days)
        sync.syncIfNeeded(user())
        assertEquals(1, fullReads(), "the whole list read again")
        val checked = assertNotNull(state().existenceCheckDate)
        assertTrue(Clock.System.now() - checked < 1.days)

        komga.requestsWithQuery.clear()
        sync.syncIfNeeded(user())
        assertEquals(0, fullReads(), "not again the same day")
    }

    @Test
    fun aMetadataEditMadeWhileClosedComesIn() = runBlocking<Unit> {
        copyMade()
        bone1.title = "Bone: edited"

        sync.syncIfNeeded(user())

        assertEquals("Bone: edited", repos.bookMetadataRepository.get(KomgaBookId(bone1.id)).title)
    }

    @Test
    fun whatKomgaDeletedLeavesTheCopy() = runBlocking<Unit> {
        copyMade()
        komga.books.remove(saga2.id)
        komga.books.remove(bone1.id)
        komga.series.remove(bone.id)
        komga.books.remove(akira1.id)
        komga.series.remove(akira.id)
        komga.libraries.remove(manga.id)

        sync.syncIfNeeded(user())

        assertNull(stored(saga2))
        assertNull(storedSeries(bone))
        assertNull(stored(bone1))
        assertNull(repos.libraryRepository.find(KomgaLibraryId(manga.id)))
        assertNull(storedSeries(akira))
        assertNotNull(stored(saga1), "still on Komga")
    }

    @Test
    fun aDownloadKomgaDeletedIsKeptAndMarked() = runBlocking<Unit> {
        val download = env.offline.downloadService.downloadBook(KomgaBookId(saga1.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(download)
        copyMade()
        komga.books.remove(saga1.id)
        komga.books.remove(saga2.id)
        komga.series.remove(saga.id)

        sync.syncIfNeeded(user())

        val kept = assertNotNull(stored(saga1))
        assertTrue(kept.fileDownloaded)
        assertTrue(kept.remoteUnavailable)
        assertNotNull(storedSeries(saga), "the download's series stays")
        assertNull(stored(saga2), "its sibling with nothing downloaded goes")
        assertEquals(1, env.downloadedFiles().size, "the file stays")
    }

    @Test
    fun progressClearedOnKomgaIsClearedHere() = runBlocking<Unit> {
        saga2.pageRead = 2
        copyMade()
        assertNotNull(repos.readProgressRepository.find(KomgaBookId(saga2.id), userId))
        saga2.pageRead = null

        sync.syncIfNeeded(user())

        assertNull(repos.readProgressRepository.find(KomgaBookId(saga2.id), userId))
    }

    @Test
    fun nothingIsRemovedWhenTheListChangedWhileBeingRead() = runBlocking<Unit> {
        repeat(600) { komga.book("x$it", bone, 10 + it, pageCount = 1) }
        copyMade()
        val lastCheck = state().existenceCheckDate
        komga.books.remove(saga2.id)
        // a scan removes a book between the two pages of the book list
        komga.beforeListPage = { path, page ->
            if (path == "/api/v1/books/list" && page == 1) komga.books.remove("x0")
        }

        sync.syncIfNeeded(user())

        assertNotNull(stored(saga2), "kept until a check reads a list that adds up")
        assertEquals(lastCheck, state().existenceCheckDate, "so the check runs again next time")
    }

    @Test
    fun whatKomgaFindsDuringTheCheckIsKept() = runBlocking<Unit> {
        copyMade()
        var found = false
        komga.beforeListPage = { path, _ ->
            if (!found && "books" in path) {
                found = true
                komga.book("late1", komga.series("late", komga.library("late-lib", "New"), "Late"), 1)
            }
        }

        sync.syncIfNeeded(user())

        assertNotNull(repos.bookRepository.find(KomgaBookId("late1")))
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId("late-lib")))
    }

    @Test
    fun localLibrariesAreLeftAlone() = runBlocking<Unit> {
        copyMade()
        val libraries = repos.libraryRepository.findAll().map { it.id }.toSet()
        komga.libraries.clear()
        komga.series.clear()
        komga.books.clear()

        sync.syncIfNeeded(user())

        val left = repos.libraryRepository.findAll().map { it.id }.toSet()
        assertEquals(emptySet(), left intersect libraries - left, "sanity")
        assertTrue(left.none { it.value == comics.id || it.value == manga.id }, "Komga's libraries are gone")
    }
}
