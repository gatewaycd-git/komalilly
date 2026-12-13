// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komelia.offline.local.DetailsUndoCopy
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.LocalSidecars
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaAlternativeTitle
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus
import java.io.File
import java.security.MessageDigest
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
import kotlin.time.Instant

/**
 * Find details on a local series: saving with an undo copy next to the books, undo (also after a restart or a
 * reinstall), and the failures that must leave the series as it was.
 */
class LocalSeriesDetailsTest {
    private val envs = mutableListOf<OfflineTestEnvironment>()
    private val temp: File = createTempDirectory("komalilly-details").toFile()
    private val root = temp.resolve("Comics").apply { mkdirs() }
    private val seriesFolder = root.resolve("Bone")
    private val meta = seriesFolder.resolve(".komalilly")
    private val book = seriesFolder.resolve("Bone 01.cbz")
    private val access = LocalFolderAccess()

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 9, 9, 9)

    @AfterTest
    fun cleanup() {
        envs.forEach { it.close() }
        // a test makes a folder read-only; make sure it can be removed
        temp.walkBottomUp().forEach { it.setWritable(true) }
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
        // the app's own: its metadata file writer is the one the app's change events use too
        val details = checkNotNull(env.offline.localSeriesDetails)
        val library: LocalLibrary = runBlocking {
            // the app's start-up scan, still running, would otherwise pick this library up and scan it alongside
            // this test's own scan: two scans at once each added the book (CI run 146: "two books for one file")
            env.offline.startupScan?.join()
            val key = checkNotNull(access.keyOf(PlatformFile(root)))
            val row = LocalDevice.newLibrary("Comics", key)
            repos.libraryRepository.save(row)
            LocalLibrary(row.id, key, Instant.fromEpochMilliseconds(0)).also { repos.localLibraryRepository.save(it) }
        }

        init {
            scan()
        }

        /** A scan, as at start-up or after the folder changed. */
        fun scan() {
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

        val seriesId: KomgaSeriesId get() = runBlocking {
            repos.seriesRepository.findAllByLibraryId(library.libraryId).single().id
        }

        fun metadata(): OfflineSeriesMetadata = runBlocking { repos.seriesMetadataRepository.find(seriesId)!! }
        fun selectedCover(): ByteArray? =
            runBlocking { repos.thumbnailSeriesRepository.findSelectedBySeriesId(seriesId)?.thumbnail }

        fun save(request: KomgaSeriesMetadataUpdateRequest = found(), cover: ByteArray? = null) = runBlocking {
            details.save(seriesId, request, cover, "AniList", "https://anilist.co/manga/30002")
        }
    }

    private fun found() = KomgaSeriesMetadataUpdateRequest(
        summary = PatchValue.Some("Three cousins lost in a valley."),
        publisher = PatchValue.Some("Cartoon Books"),
        status = PatchValue.Some(KomgaSeriesStatus.ENDED),
        genres = PatchValue.Some(listOf("Fantasy", "Humor")),
        links = PatchValue.Some(listOf(KomgaWebLink("AniList", "https://anilist.co/manga/30002"))),
    )

    private fun undoFile() = meta.resolve(LocalSeriesDetails.UNDO_FILE)

    @Test
    fun `saving keeps an undo copy, applies the fields as edits and writes them next to the books`() {
        cbz(book)
        val app = Install()
        val bookBytes = book.readBytes()
        app.save(cover = jpeg)

        val m = app.metadata()
        assertEquals("Cartoon Books", m.publisher)
        assertTrue(m.publisherLock && m.summaryLock && m.genresLock, "saved fields are edits, kept on reinstall")
        assertEquals(KomgaSeriesStatus.ENDED, m.status)
        assertFalse(m.titleLock, "fields that weren't ticked stay as they were")
        assertTrue(undoFile().isFile)
        val undo = runBlocking { app.details.undoCopy(app.seriesId) }!!
        assertEquals("AniList", undo.source)
        assertEquals(listOf("summary", "status", "publisher", "genres", "links"), undo.fields)
        assertEquals("", undo.before.publisher)
        assertTrue("publisher" !in undo.before.locked)
        assertContentEquals(jpeg, meta.resolve("cover.jpg").readBytes())
        assertContentEquals(jpeg, app.selectedCover())
        assertTrue("Cartoon Books" in meta.resolve("series.json").readText())
        assertTrue(book.readBytes().contentEquals(bookBytes), "the book file is never touched")
        // the app's own answer to the change can be writing the same file just now, by way of a temporary one
        runBlocking {
            app.env.eventually("no temporary files are left behind") { meta.list()!!.none { it.endsWith(".tmp") } }
        }
    }

    @Test
    fun `undo puts every field, its edit mark and the cover back, and drops the undo copy`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        app.save(cover = jpeg)
        runBlocking { assertTrue(app.details.checkUndo(app.seriesId).isClear) }
        runBlocking { app.details.undo(app.seriesId) }

        val after = app.metadata()
        assertEquals(before.publisher, after.publisher)
        assertEquals(before.summary, after.summary)
        assertEquals(before.status, after.status)
        assertEquals(before.genres, after.genres)
        assertEquals(before.links, after.links)
        assertFalse(after.publisherLock || after.summaryLock || after.genresLock || after.linksLock)
        assertNull(app.selectedCover(), "back to the first book's cover")
        assertFalse(undoFile().exists())
        assertFalse(meta.resolve("cover.jpg").exists())
        runBlocking { assertNull(app.details.undoCopy(app.seriesId)) }
    }

    @Test
    fun `undo keeps an edit the user had made before Find details`() {
        cbz(book)
        val app = Install()
        runBlocking {
            app.repos.seriesMetadataRepository.save(app.metadata().copy(publisher = "Mine", publisherLock = true))
        }
        app.save()
        assertEquals("Cartoon Books", app.metadata().publisher)
        runBlocking { app.details.undo(app.seriesId) }
        assertEquals("Mine", app.metadata().publisher)
        assertTrue(app.metadata().publisherLock)
    }

    @Test
    fun `undo works after a reinstall, from the copy next to the books`() {
        cbz(book)
        Install().save(cover = jpeg)

        val second = Install()
        assertEquals("Cartoon Books", second.metadata().publisher, "the saved details came back from series.json")
        assertContentEquals(jpeg, second.selectedCover(), "the saved cover came back from .komalilly")
        runBlocking { second.details.undo(second.seriesId) }
        assertEquals("", second.metadata().publisher)
        assertNull(second.selectedCover())
    }

    @Test
    fun `undo asks first when a saved field was changed since`() {
        cbz(book)
        val app = Install()
        app.save()
        runBlocking {
            app.repos.seriesMetadataRepository.save(app.metadata().copy(summary = "My own words"))
            val check = app.details.checkUndo(app.seriesId)
            assertEquals(listOf("summary"), check.changedFields)
            assertEquals(0, check.changedBooks)
        }
    }

    @Test
    fun `a fingerprint is kept only for the file it was made of, and changes nothing else`() {
        cbz(book)
        val app = Install()
        runBlocking {
            val read = app.repos.bookRepository.findAll(app.seriesId).single()
            // a scan finds the file replaced, after the fingerprint's file was read
            app.repos.bookRepository.save(read.copy(sizeBytes = read.sizeBytes + 10))
            assertFalse(app.repos.bookRepository.saveFileHash(read, "old"))
            val replaced = app.repos.bookRepository.findAll(app.seriesId).single()
            assertEquals(read.sizeBytes + 10, replaced.sizeBytes)
            assertEquals(read.fileHash, replaced.fileHash)

            assertTrue(app.repos.bookRepository.saveFileHash(replaced, "new"))
            assertEquals(replaced.copy(fileHash = "new"), app.repos.bookRepository.findAll(app.seriesId).single())
        }
    }

    @Test
    fun `undo says when a book file was replaced since`() {
        cbz(book)
        val app = Install()
        app.save()
        runBlocking {
            val b = app.repos.bookRepository.findAll(app.seriesId).single()
            app.repos.bookRepository.save(b.copy(sizeBytes = b.sizeBytes + 10))
            assertEquals(1, app.details.checkUndo(app.seriesId).changedBooks)
        }
    }

    @Test
    fun `a folder that can't be reached saves nothing anywhere`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        seriesFolder.deleteRecursively()
        assertFailsWith<DetailsSaveProblem.FolderMissing> { app.save(cover = jpeg) }
        assertEquals(before, app.metadata())
        assertNull(app.selectedCover())
    }

    @Test
    fun `when the metadata folder can't be written, nothing is changed`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        // a file where the .komalilly folder should be: the folder can't be made
        meta.writeText("in the way")
        assertFailsWith<DetailsSaveProblem.CantWrite> { app.save(cover = jpeg) }
        assertEquals(before, app.metadata())
        assertNull(app.selectedCover())
    }

    @Test
    fun `a failure after the undo copy was written puts everything back and leaves no undo copy`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        // the cover can't be written: a non-empty folder is in its place
        meta.resolve("cover.jpg").apply { mkdirs() }.resolve("x").writeText("x")
        assertFailsWith<DetailsSaveProblem.CantWrite> { app.save(cover = jpeg) }
        assertEquals(before, app.metadata())
        assertNull(app.selectedCover())
        assertFalse(undoFile().exists(), "nothing was saved, so nothing to undo")
    }

    @Test
    fun `a second save replaces the undo copy and undo brings back the first save's cover`() {
        cbz(book)
        val app = Install()
        app.save(cover = jpeg)
        app.save(
            request = KomgaSeriesMetadataUpdateRequest(publisher = PatchValue.Some("Scholastic")),
            cover = png,
        )
        assertContentEquals(png, meta.resolve("cover.png").readBytes())
        assertFalse(meta.resolve("cover.jpg").exists(), "one saved cover at a time")
        assertContentEquals(png, app.selectedCover())

        runBlocking { app.details.undo(app.seriesId) }
        assertEquals("Cartoon Books", app.metadata().publisher, "undo goes back one save")
        assertContentEquals(jpeg, app.selectedCover())
        assertContentEquals(jpeg, meta.resolve("cover.jpg").readBytes())
        assertFalse(meta.resolve("cover.png").exists())
        assertFalse(meta.list()!!.any { it.startsWith("before-") })
    }

    private fun originalFile() = meta.resolve(LocalSeriesDetails.ORIGINAL_FILE)

    @Test
    fun `restore default goes back to before the first save, however many came after`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        app.save(cover = jpeg)
        app.save(
            request = KomgaSeriesMetadataUpdateRequest(
                publisher = PatchValue.Some("Scholastic"),
                tags = PatchValue.Some(listOf("all ages")),
            ),
            cover = png,
        )
        val original = runBlocking { app.details.originalCopy(app.seriesId) }!!
        assertEquals(
            setOf("summary", "status", "publisher", "genres", "links", "tags"), original.fields.toSet(),
            "every field any save changed",
        )
        runBlocking { app.details.restoreOriginal(app.seriesId) }

        val after = app.metadata()
        assertEquals(before.publisher, after.publisher)
        assertEquals(before.tags, after.tags)
        assertEquals(before.summary, after.summary)
        assertFalse(after.publisherLock || after.tagsLock || after.summaryLock)
        assertNull(app.selectedCover())
        assertFalse(undoFile().exists())
        assertFalse(originalFile().exists())
        assertFalse(meta.list()!!.any { it.startsWith("cover.") || it.startsWith("before-") })
    }

    @Test
    fun `undoing the first save leaves nothing to restore, undoing a later one keeps it`() {
        cbz(book)
        val app = Install()
        app.save()
        assertTrue(originalFile().isFile)
        runBlocking { app.details.undo(app.seriesId) }
        assertFalse(originalFile().exists(), "back to before Find details already")

        app.save()
        app.save(request = KomgaSeriesMetadataUpdateRequest(publisher = PatchValue.Some("Scholastic")))
        runBlocking { app.details.undo(app.seriesId) }
        assertEquals("Cartoon Books", app.metadata().publisher)
        assertTrue(originalFile().isFile, "restore default still there")
        runBlocking { app.details.restoreOriginal(app.seriesId) }
        assertEquals("", app.metadata().publisher)
    }

    @Test
    fun `restore default works after a reinstall`() {
        cbz(book)
        val first = Install()
        first.save(cover = jpeg)
        first.save(request = KomgaSeriesMetadataUpdateRequest(publisher = PatchValue.Some("Scholastic")), cover = png)

        val second = Install()
        assertContentEquals(png, second.selectedCover())
        runBlocking { second.details.restoreOriginal(second.seriesId) }
        assertEquals("", second.metadata().publisher)
        assertNull(second.selectedCover())
    }

    @Test
    fun `a failed save leaves the original copy as it was`() {
        cbz(book)
        val app = Install()
        app.save()
        val text = originalFile().readText()
        meta.resolve("cover.jpg").apply { mkdirs() }.resolve("x").writeText("x")
        assertFailsWith<DetailsSaveProblem.CantWrite> {
            app.save(request = KomgaSeriesMetadataUpdateRequest(tags = PatchValue.Some(listOf("x"))), cover = jpeg)
        }
        assertEquals(text, originalFile().readText())
    }

    @Test
    fun `accents, Japanese and emoji are saved and read back exactly`() {
        cbz(book)
        val summary = "Fone Bone, Phoney & Smiley — une aventure. 骨の物語 🦴 «Ça va»"
        Install().save(
            KomgaSeriesMetadataUpdateRequest(
                summary = PatchValue.Some(summary),
                alternateTitles = PatchValue.Some(listOf(KomgaAlternativeTitle("AniList", "ボーン"))),
            ),
        )
        val second = Install()
        assertEquals(summary, second.metadata().summary)
        assertEquals(listOf("ボーン"), second.metadata().alternateTitles.map { it.title })
    }

    @Test
    fun `a rescan right after saving keeps the saved details`() {
        cbz(book)
        val app = Install()
        app.save(cover = jpeg)
        app.scan()
        assertEquals("Cartoon Books", app.metadata().publisher)
        assertContentEquals(jpeg, app.selectedCover())
    }

    @Test
    fun `two saves at once are applied one after the other`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        runBlocking {
            val a = async(Dispatchers.Default) {
                app.details.save(app.seriesId, found(), null, "AniList", null, null)
            }
            val b = async(Dispatchers.Default) {
                app.details.save(
                    app.seriesId, KomgaSeriesMetadataUpdateRequest(tags = PatchValue.Some(listOf("all ages"))),
                    null, "MangaUpdates", null, null,
                )
            }
            a.await(); b.await()
        }
        assertEquals("Cartoon Books", app.metadata().publisher)
        assertEquals(listOf("all ages"), app.metadata().tags)
        runBlocking { app.details.restoreOriginal(app.seriesId) }
        assertEquals(before.publisher, app.metadata().publisher)
        assertEquals(before.tags, app.metadata().tags)
    }

    @Test
    fun `stopped right after the undo copy was written, undo still puts everything back`() {
        cbz(book)
        val app = Install()
        val before = app.metadata()
        app.save(cover = jpeg)
        // what the app leaves when it's killed after step 1: an undo copy without "after", nothing marked first
        val copy = LocalSidecars.json.decodeFromString<DetailsUndoCopy>(undoFile().readText())
        undoFile().writeText(LocalSidecars.json.encodeToString(DetailsUndoCopy.serializer(), copy.copy(after = null)))
        val second = Install()
        runBlocking { second.details.undo(second.seriesId) }
        assertEquals(before.publisher, second.metadata().publisher)
        assertEquals(before.summary, second.metadata().summary)
        assertNull(second.selectedCover())
    }

    @Test
    fun `fingerprints are worked out after saving, kept in the book's file and taken back after a reinstall`() {
        cbz(book)
        val app = Install()
        app.save()
        runBlocking { app.details.fingerprint(app.seriesId) }
        val sha = MessageDigest.getInstance("SHA-256").digest(book.readBytes())
            .joinToString("") { "%02x".format(it) }
        val saved = runBlocking { app.repos.bookRepository.findAll(app.seriesId).single() }
        assertEquals(sha, saved.fileHash)
        val sidecar = LocalSidecars.parseBook(meta.resolve("Bone 01.cbz.json").readText())!!
        assertEquals(sha, sidecar.file?.sha256)
        assertEquals(book.length(), sidecar.file?.size)

        val second = Install()
        val restored = runBlocking { second.repos.bookRepository.findAll(second.seriesId).single() }
        assertEquals(sha, restored.fileHash, "the same file (size and date) needn't be read again")
    }

    @Test
    fun `a replaced book file doesn't take the old fingerprint`() {
        cbz(book)
        val app = Install()
        app.save()
        runBlocking { app.details.fingerprint(app.seriesId) }
        // another scan of the book, bigger and newer
        book.appendBytes(ByteArray(100))
        book.setLastModified(book.lastModified() + 5_000)
        val second = Install()
        val restored = runBlocking { second.repos.bookRepository.findAll(second.seriesId).single() }
        assertEquals("", restored.fileHash)
    }
}
