// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.komgacopy.KomgaCopyDropAction
import snd.komelia.offline.komgacopy.KomgaCopyState
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Komga copy's groundwork (Part B, step 13): while the copy is kept (the default), deleting downloads keeps the
 * books listed with their details, and turning the copy off drops what isn't downloaded, never a download.
 */
class KomgaCopyTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val repos = env.repositories
    private val settings = repos.offlineSettingsRepository

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1)
    private val volume2 = komga.book("b2", saga, 2)

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun download(book: FakeKomga.Book) {
        val last = env.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(last)
    }

    // the folders are pruned while this looks, which can fail one look
    private fun noFilesLeft() = runCatching { env.downloadedFiles().isEmpty() }.getOrDefault(false)

    private suspend fun stored(book: FakeKomga.Book) = repos.bookRepository.find(KomgaBookId(book.id))

    @Test
    fun theCopyIsKeptByDefault() = runBlocking {
        assertTrue(settings.getKomgaCopyEnabled().first())
    }

    @Test
    fun deletingTheLastDownloadKeepsTheSeriesListed() = runBlocking {
        download(volume1)

        env.offline.komgaApi.bookApi.deleteBook(KomgaBookId(volume1.id))

        val book = assertNotNull(stored(volume1), "still listed")
        assertFalse(book.fileDownloaded)
        assertEquals("Volume 1", repos.bookMetadataRepository.get(book.id).title, "its details stay")
        assertEquals(emptyList(), repos.mediaRepository.get(book.id).pages, "the page list goes with the file")
        assertNotNull(repos.seriesRepository.find(KomgaSeriesId(saga.id)))
        env.eventually("the file is gone") { noFilesLeft() }
    }

    @Test
    fun deletingASeriesDownloadsKeepsItListed() = runBlocking {
        download(volume1)
        download(volume2)

        env.offline.komgaApi.seriesApi.delete(KomgaSeriesId(saga.id))

        assertEquals(listOf(false, false), listOf(volume1, volume2).map { assertNotNull(stored(it)).fileDownloaded })
        env.eventually("the files are gone") { noFilesLeft() }
    }

    @Test
    fun withoutTheCopyDeletingTheLastDownloadRemovesTheSeries() = runBlocking {
        settings.putKomgaCopyEnabled(false)
        download(volume1)

        env.offline.komgaApi.bookApi.deleteBook(KomgaBookId(volume1.id))

        assertNull(stored(volume1))
        assertNull(repos.seriesRepository.find(KomgaSeriesId(saga.id)))
    }

    @Test
    fun turningTheCopyOffDropsWhatIsNotDownloaded() = runBlocking {
        val other = komga.series("ser2", comics, "Bone")
        val bone = komga.book("b3", other, 1)
        download(volume1) // Saga: partly downloaded (volume 2 listed without a file)
        download(bone)
        env.offline.komgaApi.bookApi.deleteBook(KomgaBookId(bone.id)) // Bone: nothing downloaded now
        val server = assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id))).mediaServerId
        repos.komgaCopyStateRepository.save(KomgaCopyState(server))

        settings.putKomgaCopyEnabled(false)
        env.offline.actions.get<KomgaCopyDropAction>().execute()

        assertNull(repos.seriesRepository.find(KomgaSeriesId(other.id)), "a series with nothing downloaded goes")
        assertTrue(assertNotNull(stored(volume1)).fileDownloaded, "downloads stay")
        assertNotNull(stored(volume2), "a partly downloaded series keeps its other books, as before the copy")
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id)))
        assertNull(repos.komgaCopyStateRepository.find(server))
        assertEquals(listOf("Volume 01.cbz"), env.downloadedFiles().map { it.substringAfterLast('/') })
    }

    @Test
    fun loggingOutForgetsAllButTheDownloads() = runBlocking {
        val manga = komga.library("lib2", "Manga")
        val berserk = komga.series("ser3", manga, "Berserk")
        val berserk1 = komga.book("b4", berserk, 1)
        val other = komga.series("ser2", comics, "Bone")
        val bone = komga.book("b3", other, 1)
        download(volume1) // Saga: partly downloaded (volume 2 listed without a file)
        komgaCopyOf(berserk1, bone) // a library and a series with nothing downloaded
        val serverId = assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id))).mediaServerId
        val server = assertNotNull(repos.mediaServerRepository.find(serverId))
        repos.komgaCopyStateRepository.save(KomgaCopyState(serverId))
        val saved = assertNotNull(env.offline.savedServers)
        saved.signedIn(server.url, "reader@example.org")

        saved.signedOut(server.url)

        assertTrue(assertNotNull(stored(volume1)).fileDownloaded, "the download stays")
        assertNull(stored(volume2), "only the downloaded books of a partly downloaded series stay")
        assertNull(repos.seriesRepository.find(KomgaSeriesId(other.id)), "a series with nothing downloaded goes")
        assertNull(repos.libraryRepository.find(KomgaLibraryId(manga.id)), "so does a library with nothing downloaded")
        assertNotNull(repos.libraryRepository.find(KomgaLibraryId(comics.id)))
        assertNull(repos.komgaCopyStateRepository.find(serverId), "the next sign-in makes the copy afresh")
        assertEquals(listOf("Volume 01.cbz"), env.downloadedFiles().map { it.substringAfterLast('/') })
        val kept = assertNotNull(repos.mediaServerRepository.find(serverId), "the server itself is still known")
        assertFalse(kept.signedIn)
    }

    /** Puts [books] (and their series and libraries) in the Komga copy, as listed but not downloaded. */
    private suspend fun komgaCopyOf(vararg books: FakeKomga.Book) {
        books.forEach { book ->
            download(book)
            env.offline.komgaApi.bookApi.deleteBook(KomgaBookId(book.id))
        }
    }
}
