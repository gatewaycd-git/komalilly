// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komga.client.book.KomgaBookId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The sync that runs when the user signs in: downloaded books follow what changed on the server, and a book
 * that is gone from the server stays on the device and stays readable.
 */
class SyncIntegrationTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val books = env.repositories.bookRepository
    private val offlineApi = env.offline.komgaApi.bookApi

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1)
    private val volume2 = komga.book("b2", saga, 2)
    private val b1 = KomgaBookId("b1")

    private val sagaFolder = "127.0.0.1_${komga.url.substringAfterLast(':')}/Comics [lib1]/Saga [ser1]"

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun download(book: FakeKomga.Book) {
        val result = env.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(result)
    }

    /** Signs in, which starts a sync in the background. */
    private suspend fun signIn() {
        env.onlineUser.value = null
        env.onlineUser.value = env.clients.userClient().getMe()
    }

    private suspend fun signInAndSync() {
        signIn()
        env.eventually("the sync finished") {
            env.repositories.offlineSettingsRepository.getDataSyncDate().first() != null
        }
    }

    @Test
    fun theSyncAsksAboutASeriesBooksOnceNotPerBook() = runBlocking {
        download(volume1)
        download(volume2)
        val before = komga.requests.size

        signInAndSync()

        val asked = komga.requests.drop(before)
        // used to be one request per book (GET /api/v1/books/b1, b2, ...) plus the series' list again
        // (the books are now in the series' list; the Komga copy lists books too, so the lists aren't counted)
        assertEquals(emptyList(), asked.filter { it == "GET /api/v1/books/b1" || it == "GET /api/v1/books/b2" })
    }

    @Test
    fun bookDeletedOnTheServerStaysReadableAndIsMarkedGone() = runBlocking {
        download(volume1)
        komga.books.remove("b1")

        signInAndSync()

        val book = assertNotNull(books.find(b1))
        assertTrue(book.remoteUnavailable, "the book should be marked as gone from the server")
        assertTrue(book.fileDownloaded)
        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
        assertEquals("b1 001.jpg", String(offlineApi.getPage(b1, 1)))
    }

    @Test
    fun seriesDeletedOnTheServerKeepsItsDownloads() = runBlocking {
        download(volume1)
        komga.series.remove("ser1")

        signInAndSync()

        assertTrue(assertNotNull(books.find(b1)).remoteUnavailable)
        assertEquals("b1 001.jpg", String(offlineApi.getPage(b1, 1)))
    }

    @Test
    fun libraryDeletedOnTheServerKeepsItsDownloads() = runBlocking {
        download(volume1)
        komga.libraries.remove("lib1")

        signInAndSync()

        assertTrue(assertNotNull(books.find(b1)).remoteUnavailable)
        assertEquals("b1 001.jpg", String(offlineApi.getPage(b1, 1)))
    }

    @Test
    fun bookAddedToADownloadedSeriesIsListedWithoutAFile() = runBlocking {
        download(volume1)
        komga.book("b3", saga, 3)

        signInAndSync()

        val added = assertNotNull(books.find(KomgaBookId("b3")), "the new book should be listed offline")
        assertFalse(added.fileDownloaded)
        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
    }

    @Test
    fun bookRenamedOnTheServerIsRenamedOfflineAndKeepsItsFile() = runBlocking {
        download(volume1)
        volume1.title = "The Beginning"
        volume2.title = "The Middle"

        signInAndSync()

        assertEquals("The Beginning", offlineApi.getOne(b1).metadata.title)
        assertEquals("The Middle", offlineApi.getOne(KomgaBookId("b2")).metadata.title)
        val book = assertNotNull(books.find(b1))
        assertTrue(book.fileDownloaded)
        assertFalse(book.remoteUnavailable)
        assertEquals("b1 001.jpg", String(offlineApi.getPage(b1, 1)))
    }

    @Test
    fun unchangedServerLeavesDownloadsAlone() = runBlocking {
        download(volume1)
        val before = books.find(b1)

        signInAndSync()

        assertEquals(before, books.find(b1))
        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
    }

    @Test
    fun syncThatHitsAServerErrorDoesNotMarkBooksGoneAndSyncsNextTime() = runBlocking {
        download(volume1)
        komga.failWith = { path -> if (path.startsWith("/api/v1/libraries")) 503 else null }
        signIn()
        env.eventually("the failed sync is in the offline log") {
            env.repositories.logJournalRepository.findAllByType(OfflineLogEntry.Type.ERROR, 20, 0)
                .content.any { it.message.startsWith("Sync failed") }
        }

        assertFalse(assertNotNull(books.find(b1)).remoteUnavailable, "a server error is not a deleted book")

        // the server recovers and the user signs in again
        komga.failWith = { null }
        komga.books.remove("b1")
        signInAndSync()
        assertTrue(assertNotNull(books.find(b1)).remoteUnavailable)
    }
}
