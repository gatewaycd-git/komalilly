// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.LocalSidecarSync
import snd.komelia.offline.local.LocalSidecarWriter
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komga.client.sse.KomgaEvent
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** Writing a local library's metadata files, and getting everything back from them after a "reinstall". */
class LocalSidecarWriterTest {
    private val envs = mutableListOf<OfflineTestEnvironment>()
    private val temp: File = createTempDirectory("komalilly-sidecars").toFile()
    private val root = temp.resolve("Comics").apply { mkdirs() }
    private val book = root.resolve("Bone/Bone 01.cbz")
    private val access = LocalFolderAccess()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun cleanup() {
        scope.cancel()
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

    /** A fresh app install: a new database, the library added again and scanned. */
    private inner class Install {
        val env = OfflineTestEnvironment().also { envs += it }
        val repos = env.repositories
        val writer = LocalSidecarWriter(
            access, repos.localLibraryRepository, repos.bookRepository, repos.bookMetadataRepository,
            repos.seriesRepository, repos.seriesMetadataRepository, repos.readProgressRepository,
        )
        val library: LocalLibrary = runBlocking {
            // the app's start-up scan, still running, would otherwise pick this library up and scan it alongside
            // this test's own scan: two scans at once each added the book (CI run 146: "two books for one file")
            env.offline.startupScan?.join()
            val key = checkNotNull(access.keyOf(PlatformFile(root)))
            val row = LocalDevice.newLibrary("Comics", key)
            repos.libraryRepository.save(row)
            LocalLibrary(row.id, key, Instant.fromEpochMilliseconds(0)).also { repos.localLibraryRepository.save(it) }
        }

        fun scan() = runBlocking {
            LocalLibraryScanner(
                access, LocalArchiveReader(), null, null, repos.seriesRepository, repos.seriesMetadataRepository,
                repos.bookMetadataAggregationRepository, repos.bookRepository, repos.bookMetadataRepository,
                repos.mediaRepository, repos.thumbnailBookRepository, repos.readProgressRepository,
                aggregateSeries = { env.offline.actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
            ).scan(library)
        }

        fun theBook() = runBlocking {
            val series = repos.seriesRepository.findAllByLibraryId(library.libraryId).single()
            val books = repos.bookRepository.findAll(series.id)
            // CI once (26 Nov, run 146) found two books for one file here; say what they were if it happens again
            check(books.size == 1) {
                "expected one book, found ${books.size}: " +
                    books.joinToString { "${it.name} | ${it.url} | ${it.id.value} | created ${it.created}" } +
                    "; folder has ${root.resolve("Bone").list()?.toList()}"
            }
            books.single()
        }

        fun theSeriesId() = runBlocking { repos.seriesRepository.findAllByLibraryId(library.libraryId).single().id }

        fun saveProgress(page: Int, at: Instant) = runBlocking {
            repos.readProgressRepository.save(
                OfflineReadProgress(
                    bookId = theBook().id, userId = LocalDevice.USER_ID, page = page, completed = false,
                    readDate = at, createdDate = at, lastModifiedDate = at,
                )
            )
        }
    }

    @Test
    fun editsAndProgressSurviveAReinstall() {
        cbz(book)
        val bookBytes = book.readBytes()
        val first = Install()
        first.scan()
        runBlocking {
            val metadata = first.repos.bookMetadataRepository.get(first.theBook().id)
            first.repos.bookMetadataRepository.save(metadata.copy(title = "Out from Boneville", titleLock = true))
            val series = first.repos.seriesMetadataRepository.find(first.theSeriesId())!!
            first.repos.seriesMetadataRepository.save(series.copy(publisher = "Cartoon Books", publisherLock = true))
        }
        first.saveProgress(page = 7, at = Instant.parse("2026-11-15T12:00:00Z"))

        runBlocking {
            first.writer.writeBook(first.theBook().id)
            first.writer.writeSeries(first.theSeriesId())
        }

        val files = root.resolve("Bone/.komalilly").list()!!.sorted()
        assertEquals(listOf("Bone 01.cbz.json", "series.json"), files, "no temporary files left behind")
        assertTrue(book.readBytes().contentEquals(bookBytes), "the book file is never touched")
        assertTrue("Cartoon Books" in root.resolve("Bone/series.json").readText(), "Komga can read the series edit")

        // uninstall, reinstall, add the same folder
        val second = Install()
        second.scan()
        val restored = second.theBook()
        assertEquals("Out from Boneville", runBlocking { second.repos.bookMetadataRepository.get(restored.id) }.title)
        val progress = runBlocking { second.repos.readProgressRepository.find(restored.id, LocalDevice.USER_ID) }
        assertEquals(7, progress?.page)
        val series = runBlocking { second.repos.seriesMetadataRepository.find(second.theSeriesId())!! }
        assertEquals("Cartoon Books", series.publisher)
        assertTrue(series.publisherLock)
    }

    @Test
    fun mylarsOtherFieldsAreKept() {
        cbz(book)
        root.resolve("Bone/series.json")
            .writeText("""{"version":"1.0.2","metadata":{"name":"Bone","comicid":"12345"}}""")
        val install = Install()
        install.scan()
        runBlocking {
            val series = install.repos.seriesMetadataRepository.find(install.theSeriesId())!!
            install.repos.seriesMetadataRepository.save(series.copy(summary = "Three cousins.", summaryLock = true))
            install.writer.writeSeries(install.theSeriesId())
        }
        val mylar = root.resolve("Bone/series.json").readText()
        assertTrue("\"comicid\": \"12345\"" in mylar)
        assertTrue("\"version\": \"1.0.2\"" in mylar)
        assertTrue("Three cousins." in mylar)
    }

    @Test
    fun nothingIsWrittenForABookOutsideALocalLibrary() {
        cbz(book)
        val install = Install()
        install.scan()
        runBlocking {
            install.repos.localLibraryRepository.delete(install.library.libraryId)
            install.writer.writeBook(install.theBook().id)
        }
        assertFalse(root.resolve("Bone/.komalilly").exists())
    }

    @Test
    fun fastPageTurnsEndWithTheLastPageWritten() {
        cbz(book)
        val install = Install()
        install.scan()
        val events = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 64)
        LocalSidecarSync(install.writer, scope, progressInterval = 300.milliseconds).start(events)
        val file = root.resolve("Bone/.komalilly/Bone 01.cbz.json")

        runBlocking {
            // emitted events are lost until the collector listens (a fixed wait failed under load)
            events.subscriptionCount.first { it > 0 }
            for (page in 1..5) {
                install.saveProgress(page, Instant.fromEpochMilliseconds(1_000L * page))
                events.emit(KomgaEvent.ReadProgressChanged(install.theBook().id, LocalDevice.USER_ID))
            }
            install.env.eventually("the last page is in the file") {
                // Windows: a read that meets the file being replaced fails (not found / in use): not yet, then
                "\"page\": 5" in (runCatching { file.readText() }.getOrNull() ?: "")
            }
        }
    }

    /** Not readable as it is (a comma too many; text in an old encoding): it was replaced, all else in it lost. */
    @Test
    fun aMylarFileThatCantBeReadStaysAsItIs() {
        cbz(book)
        val file = root.resolve("Bone/series.json")
        val commaTooMany = """{"metadata":{"name":"Bone","comicid":"12345",}}""".toByteArray()
        val oldEncoding = """{"metadata":{"name":"Bone","publisher":"Éditions"}}""".toByteArray(Charsets.ISO_8859_1)
        val install = Install()
        install.scan()
        for (bytes in listOf(commaTooMany, oldEncoding)) {
            file.writeBytes(bytes)
            runBlocking {
                val series = install.repos.seriesMetadataRepository.find(install.theSeriesId())!!
                install.repos.seriesMetadataRepository.save(series.copy(summary = "Three cousins.", summaryLock = true))
                install.writer.writeSeries(install.theSeriesId())
            }
            assertTrue(bytes.contentEquals(file.readBytes()), file.readText())
            // the edit itself is kept, in Komalilly's own file
            assertTrue("Three cousins." in root.resolve("Bone/.komalilly/series.json").readText())
        }
    }
}
