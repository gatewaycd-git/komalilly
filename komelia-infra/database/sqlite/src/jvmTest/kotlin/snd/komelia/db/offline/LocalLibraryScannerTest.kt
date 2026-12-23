// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.book.model.OfflineThumbnailBook
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalCover
import snd.komelia.offline.local.LocalCoverMaker
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.mediacontainer.PdfBoxExtractor
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.MediaProfile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import org.junit.Assume.assumeTrue
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Scanning a local library folder into the real offline database, then reading it back the way the app does:
 * Library\Series\Book layout, page order, ComicInfo.xml, covers, incremental rescans, files going and coming back.
 */
class LocalLibraryScannerTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val temp: File = createTempDirectory("komalilly-scan").toFile()
    private val root = temp.resolve("Comics").apply { mkdirs() }
    private val access = LocalFolderAccess()
    private var coversMade = 0

    /** Folders storage can't list, or lists as empty, as a card being pulled out does. */
    private var cantList: (String) -> Boolean = { false }
    private var listsEmpty: (String) -> Boolean = { false }

    private val scanner = LocalLibraryScanner(
        access = access,
        listFolder = { key ->
            if (cantList(key)) error("Can't read folder $key")
            if (listsEmpty(key)) emptyList() else access.list(key)
        },
        archives = LocalArchiveReader(),
        pdf = PdfBoxExtractor(),
        covers = LocalCoverMaker { page ->
            coversMade++
            LocalCover(page.copyOf(minOf(8, page.size)), "image/png", 2, 3)
        },
        seriesRepository = repos.seriesRepository,
        seriesMetadataRepository = repos.seriesMetadataRepository,
        aggregationRepository = repos.bookMetadataAggregationRepository,
        bookRepository = repos.bookRepository,
        bookMetadataRepository = repos.bookMetadataRepository,
        mediaRepository = repos.mediaRepository,
        thumbnailRepository = repos.thumbnailBookRepository,
        readProgressRepository = repos.readProgressRepository,
        aggregateSeries = { env.offline.actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
    )

    private lateinit var library: LocalLibrary

    @AfterTest
    fun cleanup() {
        env.close()
        temp.deleteRecursively()
    }

    private fun addLibrary() = runBlocking {
        // the app's start-up scan would otherwise pick this library up alongside the test's own scans
        env.offline.startupScan?.join()
        val key = checkNotNull(access.keyOf(PlatformFile(root)))
        val row = LocalDevice.newLibrary("Comics", key)
        repos.libraryRepository.save(row)
        library = LocalLibrary(row.id, key, Instant.fromEpochMilliseconds(0))
        repos.localLibraryRepository.save(library)
    }

    private fun cbz(file: File, pages: List<String>, comicInfo: String? = null) {
        file.parentFile.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            for (page in pages) {
                zip.putNextEntry(ZipEntry(page))
                zip.write("image $page".toByteArray())
                zip.closeEntry()
            }
            comicInfo?.let {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write(it.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun scan() = runBlocking { scanner.scan(library) }

    private fun seriesNamed(name: String) = runBlocking {
        repos.seriesRepository.findAllByLibraryId(library.libraryId).single { it.name == name }
    }

    private fun books(seriesName: String) = runBlocking {
        repos.bookRepository.findAll(seriesNamed(seriesName).id).sortedBy { it.number }
    }

    @Test
    fun foldersBecomeSeriesAndFilesBecomeBooks() {
        cbz(root.resolve("Bone/Bone 10.cbz"), listOf("1.png"))
        cbz(root.resolve("Bone/Bone 2.cbz"), listOf("1.png"))
        cbz(root.resolve("Saga [0JX7Q3G4FQ1QW]/Saga 01.cbz"), listOf("1.png"))
        cbz(root.resolve("Bone/extras/deeper.cbz"), listOf("1.png")) // deeper than Series\Book: ignored
        cbz(root.resolve(".komalilly/hidden.cbz"), listOf("1.png")) // hidden: ignored
        root.resolve("Bone/notes.txt").writeText("not a book")
        addLibrary()

        val result = scan()

        assertEquals(2, result.series)
        assertEquals(3, result.booksAdded)
        val names = runBlocking { repos.seriesRepository.findAllByLibraryId(library.libraryId).map { it.name }.toSet() }
        assertEquals(setOf("Bone", "Saga"), names)
        assertEquals(listOf("Bone 2" to 1, "Bone 10" to 2), books("Bone").map { it.name to it.number })
        val bone = seriesNamed("Bone")
        assertEquals(2, bone.bookCount)
        assertEquals("Bone", runBlocking { repos.seriesMetadataRepository.find(bone.id) }?.title)
    }

    @Test
    fun bookFilesInTheLibraryFolderMakeASeriesNamedAfterTheLibrary() {
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png"))
        cbz(root.resolve("One shot 2.cbz"), listOf("1.png"))
        cbz(root.resolve("One shot 10.cbz"), listOf("1.png"))
        root.resolve("cover.png").writeText("an image, not a book: ignored")
        root.resolve("readme.txt").writeText("not a book")
        addLibrary()

        val result = runBlocking { scanner.scan(library, "My comics") }

        assertEquals(2, result.series)
        assertEquals(3, result.booksAdded)
        assertEquals(listOf("One shot 2", "One shot 10"), books("My comics").map { it.name })
        assertEquals(listOf("Bone 01"), books("Bone").map { it.name }, "the series folder stays its own series")
        val rootSeries = seriesNamed("My comics")
        assertEquals("My comics", runBlocking { repos.seriesMetadataRepository.find(rootSeries.id) }?.title)

        // renaming the library renames the series on the next scan, keeping its id
        runBlocking { scanner.scan(library, "Comics shelf") }
        assertEquals(rootSeries.id, seriesNamed("Comics shelf").id)
        assertEquals("Comics shelf", runBlocking { repos.seriesMetadataRepository.find(rootSeries.id) }?.title)

        // when the files leave the library folder, the series' books become unavailable
        root.resolve("One shot 2.cbz").delete()
        root.resolve("One shot 10.cbz").delete()
        val rescan = runBlocking { scanner.scan(library, "Comics shelf") }
        assertEquals(2, rescan.booksMissing)
        assertTrue(seriesNamed("Comics shelf").deleted)
    }

    @Test
    fun pagesAreInNaturalOrderAndTheReaderGetsThem() {
        val pages = listOf("p/10.png", "p/2.png", "p/1.png", "p/Thumbs.db", "__MACOSX/p/._1.png")
        cbz(root.resolve("Bone/Bone 01.cbz"), pages)
        addLibrary()
        scan()

        val book = books("Bone").single()
        val media = runBlocking { repos.mediaRepository.get(book.id) }
        assertEquals(KomgaMediaStatus.READY, media.status)
        assertEquals(MediaProfile.DIVINA, media.mediaProfile)
        assertEquals(listOf("p/1.png", "p/2.png", "p/10.png"), media.pages.map { it.fileName })
        assertEquals(3, media.pageCount)

        // the same path the reader takes for a downloaded book
        val page2 = runBlocking { env.offline.komgaApi.bookApi.getPage(book.id, 2) }
        assertContentEquals("image p/2.png".toByteArray(), page2)
    }

    @Test
    fun comicInfoFillsTheBookAndTheFirstPageIsTheCover() {
        val info = "<ComicInfo><Title>The Great Cow Race</Title><Number>2</Number><Summary>Race day.</Summary>" +
            "<Writer>Jeff Smith</Writer></ComicInfo>"
        cbz(root.resolve("Bone/Bone 02.cbz"), listOf("b.png", "a.png"), info)
        addLibrary()
        scan()

        val book = books("Bone").single()
        val metadata = runBlocking { repos.bookMetadataRepository.get(book.id) }
        assertEquals("The Great Cow Race", metadata.title)
        assertEquals("2", metadata.number)
        assertEquals(2f, metadata.numberSort)
        assertEquals("Race day.", metadata.summary)
        assertEquals(listOf("Jeff Smith"), metadata.authors.map { it.name })

        val cover = assertNotNull(runBlocking { repos.thumbnailBookRepository.findSelectedByBookId(book.id) })
        assertEquals(OfflineThumbnailBook.Type.GENERATED, cover.type)
        assertContentEquals("image a.".toByteArray(), cover.thumbnail)
        // the series cover comes from its first book
        assertNotNull(runBlocking { env.offline.komgaApi.seriesApi.getDefaultThumbnail(seriesNamed("Bone").id) })
    }

    @Test
    fun cbrBooksAreReadLikeCbz() {
        assumeTrue(
            "no komelia_rar for this computer",
            File(System.getProperty("java.library.path")).list().orEmpty().isNotEmpty(),
        )
        val kinds = listOf("rar4", "rar4_solid", "rar5", "rar5_solid")
        for (kind in kinds) rar("comic_$kind.cbr", root.resolve("Bone/$kind.cbr"))
        addLibrary()
        assertEquals(kinds.size, scan().booksAdded)

        for (book in books("Bone")) {
            val media = runBlocking { repos.mediaRepository.get(book.id) }
            assertEquals(listOf("pages/1.png", "pages/2.png", "pages/10.png"), media.pages.map { it.fileName })
            assertEquals("In a RAR", runBlocking { repos.bookMetadataRepository.get(book.id) }.title)
            val cover = assertNotNull(runBlocking { repos.thumbnailBookRepository.findSelectedByBookId(book.id) })
            assertContentEquals("image 1".toByteArray(), cover.thumbnail)
            val page = runBlocking { env.offline.komgaApi.bookApi.getPage(book.id, 3) }
            assertContentEquals("image 10".toByteArray(), page)
        }
    }

    @Test
    fun aCbrThatCannotBeReadSaysWhy() {
        rar("comic_rar5_password.cbr", root.resolve("Bone/1.cbr"))
        rar("rar5_multiarchive.part01.rar", root.resolve("Bone/2.cbr"))
        addLibrary()
        assertEquals(2, scan().booksFailed)
        assertEquals(
            listOf(
                LocalBookTrouble.NEEDS_PASSWORD,
                LocalBookTrouble.IS_A_PART,
            ),
            books("Bone").map { runBlocking { repos.mediaRepository.get(it.id) }.comment },
        )
    }

    private fun rar(sample: String, file: File) {
        file.parentFile.mkdirs()
        file.writeBytes(assertNotNull(javaClass.getResourceAsStream("/rar/$sample"), sample).use { it.readBytes() })
    }

    @Test
    fun pdfAndEpubAreRecognised() {
        root.resolve("Docs").mkdirs()
        PDDocument().use { doc ->
            repeat(4) { doc.addPage(PDPage()) }
            doc.save(root.resolve("Docs/Manual.pdf"))
        }
        epub(root.resolve("Docs/Novel.epub"))
        addLibrary()
        scan()

        val (manual, novel) = books("Docs")
        val pdfMedia = runBlocking { repos.mediaRepository.get(manual.id) }
        assertEquals(MediaProfile.PDF, pdfMedia.mediaProfile)
        assertEquals(4, pdfMedia.pageCount)
        assertEquals(KomgaMediaStatus.READY, pdfMedia.status)

        val epubMedia = runBlocking { repos.mediaRepository.get(novel.id) }
        assertEquals(MediaProfile.EPUB, epubMedia.mediaProfile)
        assertEquals(KomgaMediaStatus.READY, epubMedia.status)
        assertEquals("Earthsea", runBlocking { repos.bookMetadataRepository.get(novel.id) }.title)
        val cover = runBlocking { repos.thumbnailBookRepository.findSelectedByBookId(novel.id) }
        assertContentEquals("cover".toByteArray(), cover?.thumbnail?.copyOf(5))

        // what the EPUB readers ask for, through the same offline API as for a downloaded book
        val api = env.offline.komgaApi.bookApi
        val manifest = runBlocking { api.getWebPubManifest(novel.id) }
        val chapter = manifest.readingOrder.single().href!!
        assertEquals("http://komelia/api/v1/books/${novel.id.value}/resource/OEBPS/ch1.xhtml", chapter)
        val text = runBlocking { api.getBookEpubResource(novel.id, "OEBPS/ch1.xhtml") }.decodeToString()
        assertEquals("<p>Ged</p>", text)
        assertEquals(1, runBlocking { api.getReadiumPositions(novel.id) }.total)
    }

    private fun epub(file: File) {
        file.parentFile.mkdirs()
        val files = mapOf(
            "META-INF/container.xml" to
                """<container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>""",
            "OEBPS/book.opf" to """<package xmlns="http://www.idpf.org/2007/opf">""" +
                """<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                """<dc:title>Earthsea</dc:title></metadata><manifest>""" +
                """<item id="c" href="ch1.xhtml" media-type="application/xhtml+xml"/>""" +
                """<item id="i" href="cover.png" media-type="image/png" properties="cover-image"/>""" +
                """</manifest><spine><itemref idref="c"/></spine></package>""",
            "OEBPS/ch1.xhtml" to "<p>Ged</p>",
            "OEBPS/cover.png" to "cover image",
        )
        ZipOutputStream(file.outputStream()).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test
    fun aBrokenFileIsListedAsAnErrorAndTheRestStillScan() {
        root.resolve("Bone").mkdirs()
        root.resolve("Bone/Broken.cbz").writeText("this is not a zip")
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png"))
        addLibrary()

        val result = scan()

        assertEquals(1, result.booksAdded)
        assertEquals(1, result.booksFailed)
        val broken = books("Bone").single { it.name == "Broken" }
        assertEquals(KomgaMediaStatus.ERROR, runBlocking { repos.mediaRepository.get(broken.id) }.status)
    }

    @Test
    fun rescansOnlyReadWhatChangedAndKeepEdits() {
        val file = root.resolve("Bone/Bone 01.cbz")
        cbz(file, listOf("1.png"))
        cbz(root.resolve("Bone/Bone 02.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val before = books("Bone")
        val coversAfterFirstScan = coversMade

        val again = scan()
        assertEquals(2, again.booksUnchanged)
        assertEquals(0, again.booksAdded + again.booksUpdated)
        assertEquals(coversAfterFirstScan, coversMade, "unchanged files are not read again")

        // the user renames book 1, then the file changes
        runBlocking {
            val metadata = repos.bookMetadataRepository.get(before[0].id)
            repos.bookMetadataRepository.save(metadata.copy(title = "My title", titleLock = true))
        }
        cbz(file, listOf("1.png", "2.png"))
        file.setLastModified(file.lastModified() + 60_000)

        val changed = scan()
        assertEquals(1, changed.booksUpdated)
        val after = books("Bone")
        assertEquals(before.map { it.id }, after.map { it.id }, "ids stay the same")
        assertEquals(2, runBlocking { repos.mediaRepository.get(after[0].id) }.pageCount)
        assertEquals("My title", runBlocking { repos.bookMetadataRepository.get(after[0].id) }.title)
    }

    @Test
    fun missingFilesBecomeUnavailableAndComeBack() {
        val file = root.resolve("Bone/Bone 01.cbz")
        cbz(file, listOf("1.png"))
        cbz(root.resolve("Saga/Saga 01.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val bookId = books("Bone").single().id

        val moved = temp.resolve("elsewhere.cbz")
        assertTrue(file.renameTo(moved))
        assertTrue(root.resolve("Saga").deleteRecursively())
        val gone = scan()
        assertEquals(2, gone.booksMissing)
        assertTrue(runBlocking { repos.bookRepository.get(bookId) }.deleted)
        assertTrue(seriesNamed("Saga").deleted)

        assertTrue(moved.renameTo(file))
        val back = scan()
        assertEquals(1, back.booksUpdated)
        assertFalse(runBlocking { repos.bookRepository.get(bookId) }.deleted)
        assertTrue(file.exists(), "the scanner never touches the files")
    }

    private fun readTo(bookId: KomgaBookId, page: Int) = runBlocking {
        repos.readProgressRepository.save(
            OfflineReadProgress(bookId = bookId, userId = LocalDevice.USER_ID, page = page, completed = false)
        )
    }

    private fun pageOf(bookId: KomgaBookId) =
        runBlocking { repos.readProgressRepository.find(bookId, LocalDevice.USER_ID) }?.page

    @Test
    fun aRenamedBookIsStillTheSameBook() {
        val file = root.resolve("Bone/Bone 1.cbz")
        cbz(file, listOf("1.png", "2.png"))
        cbz(root.resolve("Bone/Bone 2.cbz"), listOf("1.png", "2.png", "3.png"))
        addLibrary()
        scan()
        val before = books("Bone").first()
        readTo(before.id, 2)

        assertTrue(file.renameTo(root.resolve("Bone/Bone 001.cbz")))
        val result = scan()
        assertEquals(0, result.booksMissing + result.booksAdded)
        val after = books("Bone")
        assertEquals(2, after.size, "no leftover of the old name")
        val renamed = after.single { it.id == before.id }
        assertEquals("Bone 001", renamed.name)
        assertFalse(renamed.deleted)
        assertEquals(2, pageOf(before.id))
        assertEquals("Bone 001", runBlocking { repos.bookMetadataRepository.get(before.id) }.title)
    }

    @Test
    fun aBookMovedToAnotherSeriesIsStillTheSameBook() {
        val file = root.resolve("Unsorted/Saga 1.cbz")
        cbz(file, listOf("1.png", "2.png"))
        cbz(root.resolve("Unsorted/Other.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val before = books("Unsorted").single { it.name == "Saga 1" }
        readTo(before.id, 2)

        root.resolve("Saga").mkdirs()
        assertTrue(file.renameTo(root.resolve("Saga/Saga 1.cbz")))
        val result = scan()
        assertEquals(0, result.booksMissing + result.booksAdded)
        assertEquals(listOf(before.id), books("Saga").map { it.id })
        assertEquals(listOf("Other"), books("Unsorted").map { it.name })
        assertEquals(2, pageOf(before.id))
    }

    @Test
    fun aRenamedSeriesFolderIsStillTheSameSeries() {
        cbz(root.resolve("Bone/Bone 1.cbz"), listOf("1.png", "2.png"))
        cbz(root.resolve("Bone/Bone 2.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val series = seriesNamed("Bone")
        val before = books("Bone").map { it.id }
        readTo(before[0], 2)
        runBlocking {
            val metadata = repos.seriesMetadataRepository.find(series.id)!!
            repos.seriesMetadataRepository.save(metadata.copy(publisher = "Cartoon Books", publisherLock = true))
        }

        assertTrue(root.resolve("Bone").renameTo(root.resolve("Bone (1991)")))
        val result = scan()
        assertEquals(0, result.booksMissing + result.booksAdded)
        val all = runBlocking { repos.seriesRepository.findAllByLibraryId(library.libraryId) }
        assertEquals(listOf(series.id), all.map { it.id }, "no leftover of the old name")
        assertEquals(root.resolve("Bone (1991)").path, all.single().url)
        assertFalse(all.single().deleted)
        val after = runBlocking { repos.bookRepository.findAll(series.id) }.sortedBy { it.number }
        assertEquals(before, after.map { it.id })
        assertEquals(2, pageOf(before[0]))
        val metadata = runBlocking { repos.seriesMetadataRepository.find(series.id)!! }
        assertEquals("Cartoon Books", metadata.publisher)
        assertEquals(all.single().name, metadata.title)
    }

    @Test
    fun aCopyOfABookIsABookOfItsOwn() {
        val file = root.resolve("Bone/Bone 1.cbz")
        cbz(file, listOf("1.png"))
        addLibrary()
        scan()
        val first = books("Bone").single().id

        val copy = file.copyTo(root.resolve("Bone/Bone 1 copy.cbz"))
        copy.setLastModified(file.lastModified())
        assertEquals(1, scan().booksAdded)
        assertEquals(2, books("Bone").map { it.id }.toSet().size)
        assertTrue(first in books("Bone").map { it.id })
    }

    @Test
    fun aScanThatFindsNothingNewChangesNothing() {
        cbz(root.resolve("Bone/Bone 1.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val series = seriesNamed("Bone")
        Thread.sleep(1100) // the database keeps times to the second
        val result = scan()
        assertEquals(series.lastModified, seriesNamed("Bone").lastModified)
        assertTrue(result.changedSeries.isEmpty(), "nothing to tell the screens")
    }

    @Test
    fun pagesAnOlderVersionLeftOutComeWithAScanThatIsAskedFor() {
        cbz(root.resolve("Bone/Bone 1.cbz"), listOf("1.png", "2.bmp", "3.png"))
        cbz(root.resolve("Bone/Bone 2.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val book = books("Bone").first()
        runBlocking {
            // as it was saved when BMP wasn't known yet
            val media = repos.mediaRepository.get(book.id)
            assertEquals(3, media.pageCount)
            val pages = media.pages.filterNot { it.fileName.endsWith(".bmp") }
            repos.mediaRepository.save(media.copy(pages = pages, pageCount = pages.size))

            assertEquals(0, scanner.scan(library).booksUpdated, "a scan by itself doesn't look into every file")
            val asked = scanner.scan(library, readAgain = LocalLibraryScanner.ReadAgain.FAILED)
            assertEquals(1 to 1, asked.booksUpdated to asked.booksUnchanged)
            val now = repos.mediaRepository.get(book.id).pages.map { it.fileName }
            assertEquals(listOf("1.png", "2.bmp", "3.png"), now)
            val later = scanner.scan(library, readAgain = LocalLibraryScanner.ReadAgain.FAILED)
            assertEquals(0, later.booksUpdated, "and then it is as it should be")
        }
    }

    @Test
    fun aBookStillBeingCopiedIsReadAgain() {
        val file = root.resolve("Bone/Bone 1.cbz")
        cbz(file, listOf("1.png"))
        val whole = file.readBytes()
        // some programs make the file its full size first, then fill it: same size and, to the second, same time
        file.writeBytes(ByteArray(whole.size))
        val time = file.lastModified()
        addLibrary()
        assertEquals(1, scan().booksFailed)

        file.writeBytes(whole)
        file.setLastModified(time)
        assertEquals(1, scan().booksUpdated)
        val book = books("Bone").single()
        assertEquals(KomgaMediaStatus.READY, runBlocking { repos.mediaRepository.get(book.id) }.status)
    }

    @Test
    fun oneUnreadableFolderLeavesTheRestToTheScan() {
        cbz(root.resolve("Bone/Bone 1.cbz"), listOf("1.png"))
        cbz(root.resolve("Saga/Saga 1.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        cbz(root.resolve("Saga/Saga 2.cbz"), listOf("1.png"))
        cantList = { it.endsWith("Bone") }
        val result = scan()
        assertEquals(1, result.booksAdded)
        assertEquals(0, result.booksMissing)
        assertFalse(books("Bone").single().deleted, "not known to be gone")
    }

    @Test
    fun anEmptyAnswerFromStorageTakesNothingAway() {
        cbz(root.resolve("Bone/Bone 1.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        // a card being pulled can answer with an empty folder instead of an error
        listsEmpty = { it.endsWith("Comics") }
        assertEquals(0, scan().booksMissing)
        assertFalse(books("Bone").single().deleted)
    }

    private fun imageFolder(folder: File, pages: List<String>) {
        folder.mkdirs()
        pages.forEach { folder.resolve(it).writeText("image $it") }
    }

    @Test
    fun aFolderOfImagesIsABookWithItsPagesInOrder() {
        imageFolder(root.resolve("Bone/Bone 03"), listOf("10.jpg", "2.webp", "1.png", "notes.txt"))
        cbz(root.resolve("Bone/Bone 02.cbz"), listOf("1.png"))
        root.resolve("Bone/empty").mkdirs() // no images directly inside: not a book
        imageFolder(root.resolve("Bone/.komalilly"), listOf("x.jpg")) // hidden: not a book
        imageFolder(root.resolve("Bone/Bone 04/extras"), listOf("1.jpg")) // images one level too deep: not a book
        addLibrary()

        val result = scan()

        assertEquals(2, result.booksAdded)
        val (cbzBook, folderBook) = books("Bone")
        assertEquals("Bone 02", cbzBook.name)
        assertEquals("Bone 03", folderBook.name)
        val media = runBlocking { repos.mediaRepository.get(folderBook.id) }
        assertEquals(KomgaMediaStatus.READY, media.status)
        assertEquals(listOf("1.png", "2.webp", "10.jpg"), media.pages.map { File(it.fileName).name })
        assertEquals(listOf("image/png", "image/webp", "image/jpeg"), media.pages.map { it.mediaType })
        val expectedSize = listOf("image 1.png", "image 2.webp", "image 10.jpg").sumOf { it.length.toLong() }
        assertEquals(expectedSize, folderBook.sizeBytes)

        val page3 = runBlocking { env.offline.komgaApi.bookApi.getPage(folderBook.id, 3) }
        assertContentEquals("image 10.jpg".toByteArray(), page3)
        val cover = runBlocking { repos.thumbnailBookRepository.findSelectedByBookId(folderBook.id) }
        assertContentEquals("image 1.".toByteArray(), cover?.thumbnail)
    }

    @Test
    fun addingAnImageToAFolderBookIsNoticed() {
        val folder = root.resolve("Bone/Bone 03")
        imageFolder(folder, listOf("1.png", "2.png"))
        addLibrary()
        scan()

        folder.resolve("3.png").writeText("image 3.png")
        folder.resolve("3.png").setLastModified(System.currentTimeMillis() + 60_000)
        val again = scan()

        assertEquals(1, again.booksUpdated)
        assertEquals(3, runBlocking { repos.mediaRepository.get(books("Bone").single().id) }.pageCount)
    }

    @Test
    fun aPageEntryOutsideItsBookIsRefused() {
        imageFolder(root.resolve("Bone/Bone 03"), listOf("1.png"))
        root.resolve("secret.txt").writeText("not a page")
        addLibrary()
        scan()
        val book = books("Bone").single()
        val media = runBlocking { repos.mediaRepository.get(book.id) }
        val outside = media.pages.single().copy(fileName = root.resolve("secret.txt").path)
        runBlocking { repos.mediaRepository.save(media.copy(pages = listOf(outside))) }

        val read = runCatching { runBlocking { env.offline.komgaApi.bookApi.getPage(book.id, 1) } }
        assertTrue(read.isFailure)
    }

    @Test
    fun editsAndProgressComeBackFromTheMetadataFiles() {
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png", "2.png"))
        root.resolve("Bone/.komalilly").mkdirs()
        root.resolve("Bone/.komalilly/Bone 01.cbz.json").writeText(
            """{"format":"komalilly-book","version":1,
               "metadata":{"title":"Out from Boneville","locked":["title"]},
               "progress":{"page":2,"completed":false,"modified":"2026-11-15T10:00:00Z"}}"""
        )
        root.resolve("Bone/.komalilly/series.json").writeText(
            """{"format":"komalilly-series","version":1,"metadata":{"title":"Bone: One Volume","locked":["title"]}}"""
        )
        root.resolve("Bone/series.json").writeText("""{"metadata":{"name":"ignored","publisher":"Cartoon Books"}}""")
        addLibrary()

        scan()

        val book = books("Bone").single()
        val metadata = runBlocking { repos.bookMetadataRepository.get(book.id) }
        assertEquals("Out from Boneville", metadata.title)
        assertTrue(metadata.titleLock)
        val progress = assertNotNull(runBlocking { repos.readProgressRepository.find(book.id, LocalDevice.USER_ID) })
        assertEquals(2, progress.page)
        val series = runBlocking { repos.seriesMetadataRepository.find(seriesNamed("Bone").id) }!!
        assertEquals("Bone: One Volume", series.title)
        assertEquals("", series.publisher, "Komalilly's series file wins; Mylar's is only used without one")
    }

    @Test
    fun aMylarSeriesFileFillsTheSeries() {
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png"))
        root.resolve("Bone/series.json").writeText(
            """{"metadata":{"name":"Bone","publisher":"Cartoon Books","description_text":"Three cousins."}}"""
        )
        addLibrary()
        scan()
        val series = runBlocking { repos.seriesMetadataRepository.find(seriesNamed("Bone").id) }!!
        assertEquals("Cartoon Books", series.publisher)
        assertEquals("Three cousins.", series.summary)
    }

    @Test
    fun aChangedMetadataFileIsPickedUpOnTheNextScan() {
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png"))
        addLibrary()
        scan()
        val file = root.resolve("Bone/.komalilly/Bone 01.cbz.json")
        file.parentFile.mkdirs()
        file.writeText("""{"format":"komalilly-book","progress":{"page":1,"completed":true}}""")
        file.setLastModified(System.currentTimeMillis() + 60_000)

        scan()

        val progress = runBlocking { repos.readProgressRepository.find(books("Bone").single().id, LocalDevice.USER_ID) }
        assertEquals(true, progress?.completed)
    }

    @Test
    fun theLocalSeriesIsListedThroughTheOfflineApi() {
        cbz(root.resolve("Bone/Bone 01.cbz"), listOf("1.png"))
        addLibrary()
        scan()

        val series = runBlocking { env.offline.komgaApi.seriesApi.getOneSeries(seriesNamed("Bone").id) }
        assertEquals("Bone", series.metadata.title)
        assertEquals(1, series.booksCount)
    }

    /** The books not read yet were marked unreadable, and stayed so until a scan was asked for (23 Dec). */
    @Test
    fun aCardPulledOutWhileBooksAreReadMarksNoneUnreadable() {
        for (name in listOf("Akira", "Bone", "Saga")) {
            val file = root.resolve("$name/$name 01.cbz")
            cbz(file, listOf("1.png"))
            // long there: one that may still be arriving is tried again by itself
            file.setLastModified(System.currentTimeMillis() - 40L * 24 * 3600 * 1000)
        }
        addLibrary()
        val pulledOut = temp.resolve("pulled out")

        val failed = runCatching {
            runBlocking {
                scanner.scan(library) { done, _, _ -> if (done == 1) assertTrue(root.renameTo(pulledOut)) }
            }
        }

        assertTrue(failed.isFailure, "the scan ends")
        assertTrue(pulledOut.renameTo(root))
        val again = scan()
        assertEquals(0, again.booksFailed)
        for (name in listOf("Akira", "Bone", "Saga")) {
            val media = runBlocking { repos.mediaRepository.find(books(name).single().id) }
            assertEquals(KomgaMediaStatus.READY, media?.status, name)
        }
    }

    @Test
    fun aBrokenBookOnAFolderThatIsThereIsStillMarked() {
        root.resolve("Bone").mkdirs()
        root.resolve("Bone/Bone 01.cbz").writeText("not a comic")
        cbz(root.resolve("Bone/Bone 02.cbz"), listOf("1.png"))
        addLibrary()
        val found = scan()
        assertEquals(1, found.booksFailed)
        assertEquals(1, found.booksAdded)
    }
}
