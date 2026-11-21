// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.api.LocalRoutingApi
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Editing local series and books with the same requests Komga's Edit dialogs send, through the app's api. */
class LocalEditingTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val temp: File = createTempDirectory("komalilly-editing").toFile()
    private val folder = temp.resolve("Comics")
    private val lookup = object : LocalLibraryLookup {
        override suspend fun localLibraryIds() = repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) = repos.seriesRepository.find(seriesId)?.libraryId
        override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
    }
    private val api = LocalRoutingApi(env.offline.komgaApi, env.offline.localKomgaApi!!, lookup)

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun addLibrary(): KomgaLibraryId = runBlocking {
        val file = folder.resolve("Bone/Bone 01.cbz")
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write("page".toByteArray())
            zip.closeEntry()
        }
        val local = env.offline.localLibraries!!
        val id = (local.add(PlatformFile(folder), "Comics") as AddResult.Added).libraryId
        env.eventually("scanned") {
            val row = repos.localLibraryRepository.find(id)
            row?.lastScanDate != null && row.status == LocalLibraryStatus.READY
        }
        id
    }

    private fun theBook(libraryId: KomgaLibraryId) = runBlocking {
        repos.bookRepository.findAll(repos.seriesRepository.findAllByLibraryId(libraryId).single().id).single()
    }

    @Test
    fun aBookEditIsSavedLockedAndWrittenNextToTheBook() {
        val library = addLibrary()
        val book = theBook(library)

        runBlocking {
            api.bookApi.updateMetadata(
                book.id,
                KomgaBookMetadataUpdateRequest(
                    title = PatchValue.Some("Out from Boneville"),
                    titleLock = PatchValue.Some(true),
                    authors = PatchValue.Some(listOf(KomgaAuthor("Jeff Smith", "writer"))),
                    authorsLock = PatchValue.Some(true),
                    summary = PatchValue.None,
                ),
            )
        }

        val metadata = runBlocking { repos.bookMetadataRepository.get(book.id) }
        assertEquals("Out from Boneville", metadata.title)
        assertTrue(metadata.titleLock)
        assertEquals(listOf("Jeff Smith"), metadata.authors.map { it.name })
        assertEquals("1", metadata.number, "a field the request left alone stays as it was")
        assertEquals("Out from Boneville", runBlocking { api.bookApi.getOne(book.id) }.metadata.title)

        val file = folder.resolve("Bone/.komalilly/Bone 01.cbz.json")
        runBlocking {
            env.eventually("the edit is in the book's metadata file") {
                "Out from Boneville" in file.textWhenReadable()
            }
        }

        // a rescan keeps the edit (it's locked)
        runBlocking { env.offline.localLibraries!!.rescan(library).join() }
        assertEquals("Out from Boneville", runBlocking { repos.bookMetadataRepository.get(book.id) }.title)
    }

    @Test
    fun anEditWithoutATappedPadlockIsStillKept() {
        // the Edit dialog only sends a lock when its padlock is tapped; changing a field locks it, as in Komga
        val book = theBook(addLibrary())
        runBlocking {
            // the dialog also sends unchanged lists; they must not get locked
            api.bookApi.updateMetadata(
                book.id,
                KomgaBookMetadataUpdateRequest(
                    summary = PatchValue.Some("Race day."),
                    tags = PatchValue.Some(emptyList()),
                ),
            )
        }
        val metadata = runBlocking { repos.bookMetadataRepository.get(book.id) }
        assertTrue(metadata.summaryLock)
        assertEquals(false, metadata.tagsLock)
        val file = folder.resolve("Bone/.komalilly/Bone 01.cbz.json")
        runBlocking { env.eventually("the edit is in the file") { "Race day." in file.textWhenReadable() } }
    }

    @Test
    fun aSeriesEditIsSavedAndReachesTheSeriesFiles() {
        val library = addLibrary()
        val seriesId = runBlocking { repos.seriesRepository.findAllByLibraryId(library).single().id }

        runBlocking {
            api.seriesApi.update(
                seriesId,
                KomgaSeriesMetadataUpdateRequest(
                    summary = PatchValue.Some("Three cousins."),
                    summaryLock = PatchValue.Some(true),
                    publisher = PatchValue.Some("Cartoon Books"),
                    publisherLock = PatchValue.Some(true),
                ),
            )
        }

        val metadata = runBlocking { repos.seriesMetadataRepository.find(seriesId) }!!
        assertEquals("Three cousins.", metadata.summary)
        assertEquals("Bone", metadata.title)
        val ours = folder.resolve("Bone/.komalilly/series.json")
        val mylar = folder.resolve("Bone/series.json")
        runBlocking {
            env.eventually("the series files are written") {
                "Cartoon Books" in ours.textWhenReadable() && "Three cousins." in mylar.textWhenReadable()
            }
        }
    }

    @Test
    fun genresAndTagsAreSavedApart() {
        val library = addLibrary()
        val seriesId = runBlocking { repos.seriesRepository.findAllByLibraryId(library).single().id }
        val saved = runBlocking { repos.seriesMetadataRepository.find(seriesId) }!!

        runBlocking {
            val edited = saved.copy(genres = listOf("Fantasy"), tags = listOf("cows", "dragons"))
            repos.seriesMetadataRepository.save(edited)
        }

        // before: the tags were written from the genres, so this read back ["Fantasy"]
        val metadata = runBlocking { repos.seriesMetadataRepository.find(seriesId) }!!
        assertEquals(listOf("Fantasy"), metadata.genres)
        assertEquals(setOf("cows", "dragons"), metadata.tags.toSet())
    }
}

/**
 * The file's text, or "" while it's missing or being replaced: the app writes a temporary file and renames it over
 * the old one, and on Windows a read during the rename is refused ("used by another process"), which made the
 * polling tests above fail now and then.
 */
private fun File.textWhenReadable(): String = runCatching { readText() }.getOrDefault("")
