// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import snd.komelia.offline.server.ServerEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Keeping the Komga copy current while the app is open (Part B, step 16): Komga's live events, as the app passes
 * them on, update the copy; deletions on Komga never delete a download.
 */
class KomgaCopyLiveUpdatesTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val sync = checkNotNull(env.offline.komgaCopySync)
    private val serverEvents = checkNotNull(env.offline.komgaServerEvents)

    /** As the app passes on the events of its connection to the server shown. */
    private suspend fun MutableSharedFlow<ServerEvent>.emit(event: KomgaEvent) = emit(ServerEvent(komga.url, event))

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val bone = komga.series("ser2", comics, "Bone")
    private val saga1 = komga.book("b1", saga, 1)
    private val saga2 = komga.book("b2", saga, 2)
    private val bone1 = komga.book("b3", bone, 1)

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private val userId = KomgaUserId(FakeKomga.USER_ID)
    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))
    private suspend fun storedSeries(series: FakeKomga.Series) = repos.seriesRepository.find(KomgaSeriesId(series.id))
    private suspend fun progress(book: FakeKomga.Book) = repos.readProgressRepository.find(KomgaBookId(book.id), userId)
    private suspend fun catchUpDate() = repos.komgaCopyStateRepository.find(
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id))).mediaServerId
    )?.catchUpDate

    /** The copy made and the app online, with the start-up sync finished. */
    private suspend fun online(): KomgaUser {
        val user = env.clients.userClient().getMe()
        sync.syncIfNeeded(user)
        val before = catchUpDate()
        env.onlineUser.value = user
        env.eventually("the start-up catch-up") { catchUpDate()?.let { before == null || it > before } == true }
        return user
    }

    private fun added(book: FakeKomga.Book, series: FakeKomga.Series) =
        KomgaEvent.BookAdded(KomgaBookId(book.id), KomgaSeriesId(series.id), KomgaLibraryId(series.libraryId))

    private fun changed(book: FakeKomga.Book, series: FakeKomga.Series) =
        KomgaEvent.BookChanged(KomgaBookId(book.id), KomgaSeriesId(series.id), KomgaLibraryId(series.libraryId))

    private fun deleted(book: FakeKomga.Book, series: FakeKomga.Series) =
        KomgaEvent.BookDeleted(KomgaBookId(book.id), KomgaSeriesId(series.id), KomgaLibraryId(series.libraryId))

    @Test
    fun aBookAddedOnKomgaJoinsTheCopy() = runBlocking<Unit> {
        online()
        val saga3 = komga.book("b4", saga, 3)

        serverEvents.emit(added(saga3, saga))

        env.eventually("the new book is copied") { stored(saga3) != null }
    }

    @Test
    fun aBookInANewSeriesBringsItsSeries() = runBlocking<Unit> {
        online()
        val akira = komga.series("ser3", comics, "Akira")
        val akira1 = komga.book("b4", akira, 1)

        serverEvents.emit(KomgaEvent.SeriesAdded(KomgaSeriesId(akira.id), KomgaLibraryId(comics.id)))
        serverEvents.emit(added(akira1, akira))

        env.eventually("the series and its book are copied") { storedSeries(akira) != null && stored(akira1) != null }
    }

    @Test
    fun aMetadataEditComesIn() = runBlocking<Unit> {
        online()
        // the catch-up can't see this one: Komga doesn't date metadata edits
        bone1.title = "Bone: edited"

        serverEvents.emit(changed(bone1, bone))

        env.eventually("the new title") {
            repos.bookMetadataRepository.get(KomgaBookId(bone1.id)).title == "Bone: edited"
        }
    }

    @Test
    fun readingProgressMadeElsewhereComesIn() = runBlocking<Unit> {
        online()
        saga2.pageRead = 2
        saga2.progressModified = Clock.System.now().toString()

        serverEvents.emit(KomgaEvent.ReadProgressChanged(KomgaBookId(saga2.id), userId))

        env.eventually("the progress") { progress(saga2)?.page == 2 }
    }

    @Test
    fun markedUnreadOnKomgaClearsTheProgress() = runBlocking<Unit> {
        saga2.pageRead = 2
        online()
        assertNotNull(progress(saga2))
        saga2.pageRead = null

        serverEvents.emit(KomgaEvent.ReadProgressDeleted(KomgaBookId(saga2.id), userId))

        env.eventually("the progress is gone") { progress(saga2) == null }
    }

    @Test
    fun anotherUsersProgressIsIgnored() = runBlocking<Unit> {
        saga2.pageRead = 2
        online()

        serverEvents.emit(KomgaEvent.ReadProgressDeleted(KomgaBookId(saga2.id), KomgaUserId("someone-else")))
        delay(2_000)

        assertNotNull(progress(saga2))
    }

    @Test
    fun anotherUsersPageTurnAsksKomgaNothing() = runBlocking<Unit> {
        online()
        komga.requests.clear()

        serverEvents.emit(KomgaEvent.ReadProgressChanged(KomgaBookId(saga2.id), KomgaUserId("someone-else")))
        delay(2_000)

        // Komga sends every user's page turns; fetching the book for each was one request per page turn
        assertEquals(emptyList(), komga.requests.filter { it.contains("/api/v1/books/") })
    }

    @Test
    fun aBookDeletedOnKomgaLeavesTheCopy() = runBlocking<Unit> {
        online()
        komga.books.remove(saga2.id)

        serverEvents.emit(deleted(saga2, saga))

        env.eventually("the book is gone") { stored(saga2) == null }
        assertNotNull(stored(saga1), "its sibling stays")
    }

    @Test
    fun aDownloadDeletedOnKomgaIsKeptAndMarked() = runBlocking<Unit> {
        val download = env.offline.downloadService.downloadBook(KomgaBookId(saga1.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(download)
        online()
        komga.books.remove(saga1.id)

        serverEvents.emit(deleted(saga1, saga))

        env.eventually("marked as gone from Komga") { stored(saga1)?.remoteUnavailable == true }
        assertTrue(assertNotNull(stored(saga1)).fileDownloaded)
        assertEquals(1, env.downloadedFiles().size, "the file stays")
    }

    @Test
    fun aDeletedSeriesWithNothingDownloadedLeavesTheCopy() = runBlocking<Unit> {
        online()
        komga.books.remove(bone1.id)
        komga.series.remove(bone.id)

        serverEvents.emit(KomgaEvent.SeriesDeleted(KomgaSeriesId(bone.id), KomgaLibraryId(comics.id)))

        env.eventually("the series is gone") { storedSeries(bone) == null && stored(bone1) == null }
    }

    @Test
    fun aDeletedLibraryKeepsItsDownloads() = runBlocking<Unit> {
        val download = env.offline.downloadService.downloadBook(KomgaBookId(saga1.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(download)
        online()
        komga.books.clear()
        komga.series.clear()
        komga.libraries.clear()

        serverEvents.emit(KomgaEvent.LibraryDeleted(KomgaLibraryId(comics.id)))

        env.eventually("nothing downloaded is gone") { stored(saga2) == null && storedSeries(bone) == null }
        assertTrue(assertNotNull(stored(saga1)).fileDownloaded)
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id)), "the download's library stays")
    }

    @Test
    fun aScanBecomesOneCatchUp() = runBlocking<Unit> {
        online()
        val now = Clock.System.now().toString()
        val books = (1..60).map { komga.book("x$it", bone, 10 + it, pageCount = 1).apply { lastModified = now } }
        komga.requests.clear()

        books.forEach { serverEvents.emit(added(it, bone)) }

        env.eventually("every new book is copied") { books.all { stored(it) != null } }
        val single = Regex("GET /api/v1/books/.+")
        assertEquals(emptyList(), komga.requests.filter { it.matches(single) }, "no request per book")
    }

    @Test
    fun nothingHappensOffline() = runBlocking<Unit> {
        online()
        env.onlineUser.value = null
        val saga3 = komga.book("b4", saga, 3)

        serverEvents.emit(added(saga3, saga))
        delay(2_000)

        assertNull(stored(saga3))
    }
}
