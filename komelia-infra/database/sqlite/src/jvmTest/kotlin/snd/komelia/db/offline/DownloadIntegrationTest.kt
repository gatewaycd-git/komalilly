// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.sync.DownloadFolderException
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komga.client.book.KomgaBookId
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
 * Downloading and deleting books end to end: the real download service, import code and SQLite database against
 * a [FakeKomga] over HTTP. What must hold is what the user sees: a finished download is on disk and readable
 * offline, and a failed one leaves neither a broken file nor a book that claims to be downloaded.
 */
class DownloadIntegrationTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val books = env.repositories.bookRepository

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1)
    private val volume2 = komga.book("b2", saga, 2)
    private val volume3 = komga.book("b3", saga, 3)

    private val serverFolder = "127.0.0.1_${komga.url.substringAfterLast(':')}"
    private val sagaFolder = "$serverFolder/Comics [lib1]/Saga [ser1]"

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    private suspend fun download(book: FakeKomga.Book): DownloadEvent =
        env.offline.downloadService.downloadBook(KomgaBookId(book.id)).toList().last()

    private suspend fun delete(book: FakeKomga.Book) =
        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId(book.id))

    private suspend fun stored(book: FakeKomga.Book) = books.find(KomgaBookId(book.id))

    @Test
    fun downloadedBookIsOnDiskAndReadableOffline() = runBlocking {
        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume1))

        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
        assertTrue(env.downloads.resolve("$sagaFolder/Volume 01.cbz").readBytes().contentEquals(volume1.file))

        val book = assertNotNull(stored(volume1))
        assertTrue(book.fileDownloaded)
        assertFalse(book.remoteUnavailable)

        val offlineApi = env.offline.komgaApi.bookApi
        assertEquals("Volume 1", offlineApi.getOne(KomgaBookId("b1")).metadata.title)
        assertEquals(3, offlineApi.getBookPages(KomgaBookId("b1")).size)
        assertEquals("b1 002.jpg", String(offlineApi.getPage(KomgaBookId("b1"), 2)))
    }

    /** The download folder is on a drive that isn't there, or may not be written to: not the server's fault. */
    @Test
    fun aDownloadFolderThatCantBeUsedIsSaidSo() = runBlocking {
        env.downloads.deleteRecursively()
        env.downloads.writeText("no folder")

        val error = assertIs<DownloadEvent.BookDownloadError>(download(volume1)).error
        assertIs<DownloadFolderException>(error)
        assertEquals(ErrorKind.OWN_WORDS, errorKind(error), "it was told as a server that can't be reached")
        assertFalse(stored(volume1)?.fileDownloaded == true)

        env.downloads.delete()
        env.downloads.mkdirs()
        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume1), "with the folder back, it works")
        Unit
    }

    @Test
    fun downloadingASeriesSkipsItsUnavailableBooks() = runBlocking {
        // a book Komga marks deleted has no file: the series download must not try it (it can only fail).
        // The fake answers the book search with every book, so this also covers a server ignoring the condition.
        volume2.deleted = true
        env.offline.taskEmitter.downloadSeries(KomgaSeriesId(saga.id))

        // finished files only: a download in progress is a ".part" file and counts as a file too
        env.eventually("the available books are downloaded") {
            env.downloadedFiles().let { files -> files.size == 2 && files.none { it.endsWith(".part") } }
        }
        assertEquals(listOf("$sagaFolder/Volume 01.cbz", "$sagaFolder/Volume 03.cbz"), env.downloadedFiles())
        val fileRequest = "GET /api/v1/books/${volume2.id}/file"
        assertTrue(komga.requests.none { it == fileRequest }, "the unavailable book was requested")
    }

    @Test
    fun otherBooksOfTheSeriesAreListedWithoutFiles() = runBlocking {
        download(volume1)

        val siblings = listOf(volume2, volume3).map { assertNotNull(stored(it), "${it.id} should be listed") }
        assertTrue(siblings.none { it.fileDownloaded })
        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
        assertEquals(3, books.findAll(KomgaSeriesId("ser1")).size)
    }

    @Test
    fun downloadingAListedSiblingTurnsItIntoARealDownload() = runBlocking {
        download(volume1)
        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume2))

        assertTrue(assertNotNull(stored(volume2)).fileDownloaded)
        assertEquals(listOf("$sagaFolder/Volume 01.cbz", "$sagaFolder/Volume 02.cbz"), env.downloadedFiles())
        assertEquals(3, books.findAll(KomgaSeriesId("ser1")).size)
    }

    /** Komga makes a book's cover anew when it reads the file again: the one it has just named is gone then. */
    @Test
    fun aCoverMadeAnewMeanwhileDoesntStopTheDownload() = runBlocking {
        komga.coversNamed["b1"] = listOf("before", "after")
        komga.coversNamed["ser1"] = listOf("before", "after")
        komga.covers["after"] = byteArrayOf(1, 2, 3)

        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume1))
        val cover = env.repositories.thumbnailBookRepository.findSelectedByBookId(KomgaBookId("b1"))
        assertEquals("after", cover?.id?.value)
    }

    @Test
    fun aCoverThatCantBeHadDoesntStopTheDownload() = runBlocking {
        komga.coversNamed["b1"] = listOf("gone")
        komga.coversNamed["ser1"] = listOf("gone")

        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume1))
        assertNull(env.repositories.thumbnailBookRepository.findSelectedByBookId(KomgaBookId("b1")))
    }

    @Test
    fun connectionDroppingMidDownloadLeavesNothingBehind() = runBlocking {
        komga.cutFilesAfter = 100

        assertIs<DownloadEvent.BookDownloadError>(download(volume1))

        assertEquals(emptyList(), env.downloadedFiles(), "a partial file was left on disk")
        assertNull(stored(volume1), "the book must not be listed as downloaded")
    }

    @Test
    fun failedRedownloadKeepsTheCopyThatWorks() = runBlocking {
        download(volume1)
        komga.cutFilesAfter = 100

        assertIs<DownloadEvent.BookDownloadError>(download(volume1))

        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
        assertTrue(env.downloads.resolve("$sagaFolder/Volume 01.cbz").readBytes().contentEquals(volume1.file))
        assertTrue(assertNotNull(stored(volume1)).fileDownloaded)
    }

    @Test
    fun downloadThatCannotBeImportedIsRemovedAgain() = runBlocking {
        komga.failWith = { path -> if (path.endsWith("/pages")) 500 else null }

        assertIs<DownloadEvent.BookDownloadError>(download(volume1))

        assertEquals(emptyList(), env.downloadedFiles(), "the file stayed although the book isn't usable")
        assertNull(stored(volume1))
    }

    @Test
    fun redownloadReplacesTheFileWithTheServersNewVersion() = runBlocking {
        download(volume1)
        volume1.file = FakeKomga.cbz(mapOf("001.jpg" to "second edition".encodeToByteArray()))

        assertIs<DownloadEvent.BookDownloadCompleted>(download(volume1))

        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), env.downloadedFiles())
        assertEquals("second edition", String(env.offline.komgaApi.bookApi.getPage(KomgaBookId("b1"), 1)))
    }

    @Test
    fun deletingOneOfTwoDownloadsKeepsItListedWithoutAFile() = runBlocking {
        download(volume1)
        download(volume2)

        delete(volume1)

        assertFalse(assertNotNull(stored(volume1), "still listed, as unavailable").fileDownloaded)
        assertTrue(assertNotNull(stored(volume2)).fileDownloaded)
        env.eventually("only volume 2's file is left") {
            env.downloadedFiles() == listOf("$sagaFolder/Volume 02.cbz")
        }
    }

    @Test
    fun deletingTheLastDownloadRemovesTheWholeSeries() = runBlocking {
        download(volume1)

        delete(volume1)

        assertEquals(emptyList(), books.findAll(KomgaSeriesId("ser1")))
        assertNull(env.repositories.seriesRepository.find(KomgaSeriesId("ser1")))
        env.eventually("the file and its emptied folders are gone") { env.downloads.list()?.isEmpty() == true }
    }

    @Test
    fun findAllDownloadedListsOnlyBooksWithAFileOnTheDevice() = runBlocking {
        // the download badges and Settings > Storage read this one query instead of walking every series
        download(volume1)
        download(volume2)
        delete(volume1) // still listed (series has another download), but no file

        assertEquals(listOf("b2"), books.findAllDownloaded().map { it.id.value })
        // volume 3 is listed as a sibling of the downloads without a file
        assertFalse(assertNotNull(stored(volume3)).fileDownloaded)
    }
}
