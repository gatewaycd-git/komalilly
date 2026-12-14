// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.OpenedBooks
import snd.komelia.api.SwitchingKomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.komga.api.model.canBeRead
import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.local.LocalEntry
import snd.komelia.offline.opened.IncomingFile
import snd.komelia.offline.opened.OpenedFiles
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Books opened from another app: read and remembered, and in nothing else of the app. */
class OpenedFilesTest {
    private val env = OfflineTestEnvironment()
    private val folder: File = createTempDirectory("komalilly-opened").toFile()
    private val opened get() = env.openedFiles

    @AfterTest
    fun cleanup() {
        env.close()
        folder.deleteRecursively()
    }

    private fun comic(name: String, pages: Int = 4) = folder.resolve(name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            repeat(pages) {
                zip.putNextEntry(ZipEntry("$it.jpg"))
                zip.write("picture $it".toByteArray())
            }
        }
    }

    private suspend fun OpenedFiles.open(
        file: File,
        fingerprint: String = "one",
        modified: Long = file.lastModified(),
        kind: LocalBookKind = LocalBookKind.ZIP,
    ): KomgaBookId {
        val entry = LocalEntry(file.path, file.name, isDirectory = false, size = file.length(), lastModified = modified)
        return open(IncomingFile(entry, kind, fingerprint))
    }

    @Test
    fun isReadAndLeftAsItWas() = runBlocking {
        val file = comic("Saga 01.cbz")
        val before = file.readBytes()
        val id = opened.open(file)

        val book = opened.bookApi.getOne(id)
        assertTrue(book.canBeRead)
        assertEquals("Saga 01", book.metadata.title)
        assertEquals(4, opened.bookApi.getBookPages(id).size)
        assertContentEquals("picture 1".toByteArray(), opened.bookApi.getPage(id, 2))
        assertTrue(opened.bookApi.isContentLocal(id))
        // what the reader asks for besides
        assertEquals("Saga 01", opened.seriesApi.getOneSeries(book.seriesId).metadata.title)
        assertNull(runCatching { opened.bookApi.getBookSiblingNext(id) }.getOrNull())

        opened.bookApi.markReadProgress(id, KomgaBookReadProgressUpdateRequest(3))
        assertContentEquals(before, file.readBytes())
        assertEquals(listOf("Saga 01.cbz"), folder.list()?.toList())
    }

    @Test
    fun nothingOfItIsInTheApp() = runBlocking {
        val id = opened.open(comic("Saga.cbz"))
        assertEquals(emptyList(), env.repositories.bookRepository.findAllDownloaded())
        assertNull(env.repositories.bookRepository.find(id))
        assertNull(env.repositories.libraryRepository.find(OpenedFiles.LIBRARY_ID))
        assertEquals(emptyList(), env.repositories.localLibraryRepository.findAll())
    }

    @Test
    fun thePlaceIsKeptWhereverTheFileIsNow() = runBlocking {
        val file = comic("Saga.cbz")
        val id = opened.open(file)
        opened.bookApi.markReadProgress(id, KomgaBookReadProgressUpdateRequest(3))

        val moved = folder.resolve("Saga (1).cbz").also { file.renameTo(it) }
        assertEquals(id, opened.open(moved))
        val book = opened.bookApi.getOne(id)
        assertEquals(3, book.readProgress?.page)
        assertEquals("Saga (1)", book.metadata.title)
        assertContentEquals("picture 0".toByteArray(), opened.bookApi.getPage(id, 1))
    }

    @Test
    fun anotherFileOfTheSameNameIsAnotherBook() = runBlocking {
        val first = opened.open(comic("Saga.cbz"))
        opened.bookApi.markReadProgress(first, KomgaBookReadProgressUpdateRequest(3))
        val second = opened.open(comic("Saga.cbz", pages = 6), fingerprint = "two")
        assertNull(opened.bookApi.getOne(second).readProgress)
        assertEquals(6, opened.bookApi.getBookPages(second).size)
    }

    @Test
    fun thePlaceIsKeptOverARestart() = runBlocking {
        val file = comic("Saga.cbz")
        val id = opened.open(file)
        opened.bookApi.markReadProgress(id, KomgaBookReadProgressUpdateRequest(3))
        env.close(keepFiles = true)
        val again = OfflineTestEnvironment(env.folder, env.komga)
        // some apps don't say when a file was changed
        assertEquals(id, again.openedFiles.open(file, modified = 0))
        assertEquals(3, again.openedFiles.bookApi.getOne(id).readProgress?.page)
        again.close(keepFiles = true)
    }

    @Test
    fun aDamagedFileSaysSoAndIsLookedAtAgain() = runBlocking {
        val file = folder.resolve("Broken.cbz").apply { writeText("not a comic") }
        val id = opened.open(file)
        assertFalse(opened.bookApi.getOne(id).canBeRead)
        comic("Broken.cbz")
        assertEquals(id, opened.open(file))
        assertTrue(opened.bookApi.getOne(id).canBeRead)
    }

    @Test
    fun aProtectedOneOpensWithItsPassword() = runBlocking {
        val file = folder.resolve("Secret.cbz")
        File("../../rar/src/jvmTest/resources/zip/password-aes.cbz").copyTo(file)
        val id = opened.open(file)
        assertEquals(LocalBookTrouble.NEEDS_PASSWORD, opened.bookApi.getOne(id).media.comment)
        assertFalse(opened.unlock(id, "rose", kept = true))
        assertTrue(opened.unlock(id, "lily", kept = true))
        val book = opened.bookApi.getOne(id)
        assertTrue(book.canBeRead)
        assertEquals("Secret", book.metadata.title)
    }

    /** The readers ask the app's own api; only these books go elsewhere, and no other. */
    @Test
    fun theAppsApiFindsIt() = runBlocking {
        val id = opened.open(comic("Saga.cbz"))
        val nothingLocal = object : LocalLibraryLookup {
            override suspend fun localLibraryIds() = emptySet<KomgaLibraryId>()
            override suspend fun libraryOfSeries(seriesId: KomgaSeriesId): KomgaLibraryId? = null
            override suspend fun libraryOfBook(bookId: KomgaBookId): KomgaLibraryId? = null
        }
        val api = LocalRoutingApi(
            current = env.offline.komgaApi.withoutServer(),
            local = env.offline.localKomgaApi!!,
            lookup = nothingLocal,
            opened = object : OpenedBooks {
                override suspend fun ofBook(id: KomgaBookId): KomgaBookApi? =
                    opened.bookApi.takeIf { OpenedFiles.isOne(id) }

                override suspend fun ofSeries(id: KomgaSeriesId): KomgaSeriesApi? =
                    opened.seriesApi.takeIf { OpenedFiles.isOne(id) }
            },
        )
        val book = api.bookApi.getOne(id)
        assertEquals("Saga", api.seriesApi.getOneSeries(book.seriesId).metadata.title)
        assertEquals(emptyList(), api.bookApi.getAllReadListsByBook(id))
        // with "hide deleted books" on, a series' deleted books are looked up to count the others
        val counted = SwitchingKomgaApi(MutableStateFlow(api), hideDeleted = { true })
        assertEquals(1, counted.seriesApi.getOneSeries(book.seriesId).booksCount)
        assertFailsWith<Exception> { api.bookApi.getOne(KomgaBookId("another")) }
        Unit
    }
}
