// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import snd.komelia.finder.BookChange
import snd.komelia.finder.BookDetailsSaver
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalBookCopyStore
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.LocalSidecars
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Find details on a local series' books, through the app's own book calls: the details land in each book's metadata
 * file, the undo copy sits next to the books, and undo works after a restart or a reinstall.
 */
class LocalBookDetailsTest {
    private val envs = mutableListOf<OfflineTestEnvironment>()
    private val temp: File = createTempDirectory("komalilly-book-details").toFile()
    private val root = temp.resolve("Comics").apply { mkdirs() }
    private val seriesFolder = root.resolve("Bone")
    private val meta = seriesFolder.resolve(".komalilly")
    private val book = seriesFolder.resolve("Bone 01.cbz")
    private val access = LocalFolderAccess()

    @AfterTest
    fun cleanup() {
        envs.forEach { it.close() }
        temp.deleteRecursively()
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
        }
    }

    /** One app install: its own database; the library added and scanned. */
    private inner class Install {
        val env = OfflineTestEnvironment().also { envs += it }
        val repos = env.repositories
        val library: LocalLibrary = runBlocking {
            // the app's start-up scan would otherwise pick this library up alongside the test's own scan
            env.offline.startupScan?.join()
            val key = checkNotNull(access.keyOf(PlatformFile(root)))
            val row = LocalDevice.newLibrary("Comics", key)
            repos.libraryRepository.save(row)
            LocalLibrary(row.id, key, Instant.fromEpochMilliseconds(0)).also { repos.localLibraryRepository.save(it) }
        }

        init {
            runBlocking {
                LocalLibraryScanner(
                    access, LocalArchiveReader(), null, null, repos.seriesRepository, repos.seriesMetadataRepository,
                    repos.bookMetadataAggregationRepository, repos.bookRepository, repos.bookMetadataRepository,
                    repos.mediaRepository, repos.thumbnailBookRepository, repos.readProgressRepository,
                    aggregateSeries = { env.offline.actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
                    seriesThumbnails = repos.thumbnailSeriesRepository,
                ).scan(library)
            }
        }

        val seriesId get() = runBlocking { repos.seriesRepository.findAllByLibraryId(library.libraryId).single().id }
        val bookId get() = runBlocking { repos.bookRepository.findAll(seriesId).single().id }
        val saver = BookDetailsSaver(
            checkNotNull(env.offline.localKomgaApi).bookApi,
            { checkNotNull(env.offline.localBookCopies) },
        )

        fun summary() = runBlocking { repos.bookMetadataRepository.get(bookId).summary }
    }

    private fun found() = KomgaBookMetadataUpdateRequest(
        summary = PatchValue.Some("Three cousins lost in a valley."),
        releaseDate = PatchValue.Some(LocalDate(1991, 7, 1)),
        authors = PatchValue.Some(listOf(KomgaAuthor("Jeff Smith", "writer"))),
    )

    /** The book's metadata file is written when the app's change event is handled: give it a moment. */
    private fun bookSidecarSummary(): String? {
        val file = meta.resolve("Bone 01.cbz.json")
        val until = Clock.System.now().toEpochMilliseconds() + 5_000
        while (Clock.System.now().toEpochMilliseconds() < until) {
            if (file.exists()) {
                // Windows: not readable in the moment the app puts a new one in its place
                val text = try {
                    file.readText()
                } catch (ignored: java.io.IOException) {
                    ""
                }
                val s = LocalSidecars.parseBook(text)?.metadata?.summary
                if (s != null) return s
            }
            Thread.sleep(50)
        }
        return null
    }

    @Test
    fun `saving puts the details in the book and its metadata file, with the undo copy next to the books`() {
        cbz(book)
        val app = Install()
        runBlocking { app.saver.save(app.seriesId, listOf(BookChange(app.bookId, found())), "ComicVine") }
        assertEquals("Three cousins lost in a valley.", app.summary())
        assertEquals("Three cousins lost in a valley.", bookSidecarSummary())
        assertTrue(meta.resolve("find-details-books-undo.json").exists())
        assertFalse(bookFileChanged(), "the book file itself is never written")
    }

    @Test
    fun `undo works after a reinstall, from the copy next to the books`() {
        cbz(book)
        val first = Install()
        runBlocking { first.saver.save(first.seriesId, listOf(BookChange(first.bookId, found())), "ComicVine") }
        bookSidecarSummary()

        val second = Install()
        assertEquals("Three cousins lost in a valley.", second.summary(), "the details came back from the book's file")
        runBlocking { second.saver.undo(second.seriesId) }
        assertEquals("", second.summary())
        assertFalse(meta.resolve("find-details-books-undo.json").exists())
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    private val coverFile get() = meta.resolve("Bone 01.cbz.cover.jpg")

    /** The cover file is written when the app's change event is handled: give it a moment. */
    private fun waitFor(what: () -> Boolean): Boolean {
        val until = Clock.System.now().toEpochMilliseconds() + 5_000
        while (Clock.System.now().toEpochMilliseconds() < until) {
            if (what()) return true
            Thread.sleep(50)
        }
        return false
    }

    @Test
    fun `a chosen cover is kept next to the book, comes back after a reinstall, and goes with undo`() {
        cbz(book)
        val first = Install()
        val change = BookChange(first.bookId, found(), cover = jpeg)
        runBlocking { first.saver.save(first.seriesId, listOf(change), "ComicVine") }
        assertTrue(waitFor { coverFile.exists() }, "the cover is written next to the book")
        assertTrue(coverFile.readBytes().contentEquals(jpeg))

        val second = Install()
        val shown = runBlocking { second.repos.thumbnailBookRepository.findSelectedByBookId(second.bookId) }
        assertTrue(shown?.thumbnail?.contentEquals(jpeg) == true, "the reinstalled app shows the chosen cover")

        runBlocking { second.saver.undo(second.seriesId) }
        assertTrue(waitFor { !coverFile.exists() }, "undo takes the cover file away too")
        val after = runBlocking { second.repos.thumbnailBookRepository.findSelectedByBookId(second.bookId) }
        assertFalse(after?.thumbnail?.contentEquals(jpeg) == true, "the page cover is shown again")
    }

    private val originalBytes by lazy { book.readBytes() }

    private fun bookFileChanged() = !book.readBytes().contentEquals(originalBytes)
}
