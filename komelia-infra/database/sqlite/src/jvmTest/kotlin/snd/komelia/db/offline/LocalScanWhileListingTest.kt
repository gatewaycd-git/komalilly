// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.book.KomgaBookSearch
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * Home lists books while the first scan of a new local library runs. A book was written in steps (the book, then
 * its details), so a list read in between found a book without its details and failed with "Attempt to invoke
 * virtual method 'float java.lang.Number.floatValue()' on a null object reference" (found on a clean install).
 */
class LocalScanWhileListingTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val temp: File = createTempDirectory("komalilly-scan-list").toFile()
    private val root = temp.resolve("Comics").apply { mkdirs() }
    private val access = LocalFolderAccess()

    /** Lists the books the way Home does (the read-only connection) every time the scanner saves a book row. */
    private inner class ListingBookRepository(private val inner: OfflineBookRepository) :
        OfflineBookRepository by inner {
        val listed = mutableListOf<Int>()

        override suspend fun save(book: OfflineBook) {
            inner.save(book)
            listed += repos.bookDtoRepository
                .findAll(LocalDevice.USER_ID, KomgaBookSearch(), KomgaPageRequest(size = 100), downloadedOnly = false)
                .content.size
        }
    }

    private val listing = ListingBookRepository(repos.bookRepository)

    private val scanner = LocalLibraryScanner(
        access = access,
        archives = LocalArchiveReader(),
        pdf = null,
        covers = null,
        seriesRepository = repos.seriesRepository,
        seriesMetadataRepository = repos.seriesMetadataRepository,
        aggregationRepository = repos.bookMetadataAggregationRepository,
        bookRepository = listing,
        bookMetadataRepository = repos.bookMetadataRepository,
        mediaRepository = repos.mediaRepository,
        thumbnailRepository = repos.thumbnailBookRepository,
        readProgressRepository = repos.readProgressRepository,
        aggregateSeries = { env.offline.actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
        transactionTemplate = repos.transactionTemplate,
    )

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun cbz(file: File) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("image".toByteArray())
            zip.closeEntry()
        }
    }

    @Test
    fun booksListedDuringTheFirstScanNeverLackTheirDetails() = runBlocking {
        cbz(root.resolve("Saga/Saga 01.cbz"))
        cbz(root.resolve("Saga/Saga 02.cbz"))
        cbz(root.resolve("Loose one.cbz"))
        // the app's start-up scan would otherwise pick this library up alongside the test's own scan
        env.offline.startupScan?.join()
        val key = checkNotNull(access.keyOf(PlatformFile(root)))
        val row = LocalDevice.newLibrary("Comics", key)
        repos.libraryRepository.save(row)
        val library = LocalLibrary(row.id, key, Instant.fromEpochMilliseconds(0))
        repos.localLibraryRepository.save(library)

        scanner.scan(library) // a list read mid-scan used to throw here

        // each list saw only finished books: none before the first one is complete, and so on
        assertEquals(listOf(0, 1, 2), listing.listed)
        val all = repos.bookDtoRepository
            .findAll(LocalDevice.USER_ID, KomgaBookSearch(), KomgaPageRequest(size = 100), downloadedOnly = false)
        assertEquals(3, all.content.size)
    }
}
