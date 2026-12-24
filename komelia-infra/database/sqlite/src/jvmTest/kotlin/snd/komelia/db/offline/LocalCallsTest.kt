// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalCover
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Progression
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.library.SeriesCover
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * The calls the screens make, put to a local library ([EveryCallLiveTest] puts them to a Komga): each does its work or
 * says that it can't, and none of them ever touches the user's own files.
 */
class LocalCallsTest {
    // the first page itself is the cover
    private val env = OfflineTestEnvironment(coverMaker = { page -> LocalCover(page, "image/png", 20, 30) })
    private val folder: File = createTempDirectory("komalilly-calls").toFile()
    private val api = checkNotNull(env.offline.localKomgaApi)
    private val all = KomgaPageRequest(unpaged = true)
    private var library = KomgaLibraryId("")
    private lateinit var files: Map<String, List<Byte>>

    private fun userFiles() = folder.walkTopDown()
        .filter { it.isFile && it.extension in setOf("cbz", "epub") }
        .associate { it.relativeTo(folder).invariantSeparatorsPath to it.readBytes().toList() }

    @BeforeTest
    fun addTheLibrary() = runBlocking {
        SearchQuestions.write(folder, listOf("Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Bone/Bone 03.cbz"))
        TestBooks.epub(folder.resolve("Alice/Alice.epub"))
        files = userFiles()
        library = (env.offline.localLibraries!!.add(PlatformFile(folder), "Mine") as AddResult.Added).libraryId
        env.eventually("it is scanned") {
            val row = env.repositories.localLibraryRepository.find(library)
            row?.lastScanDate != null && row.status == LocalLibraryStatus.READY
        }
    }

    @AfterTest
    fun theFilesAreAsTheyWere() {
        val after = userFiles()
        env.close()
        folder.deleteRecursively()
        assertEquals(files.keys, after.keys, "no file of the user's is gone")
        assertEquals(files, after, "or changed")
    }

    private suspend fun books() =
        api.bookApi.getBookList(allOfBooks { library { isEqualTo(library) } }, null, all).content.sortedBy { it.name }

    private suspend fun series() =
        api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(library) } }, null, all).content
            .associateBy { it.name }

    @Test
    fun aBook() = runBlocking {
        assertEquals(listOf("Alice", "Bone 01", "Bone 02", "Bone 03"), books().map { it.name })
        val (one, two, three) = books().drop(1)

        assertNull(api.bookApi.getBookSiblingPrevious(one.id))
        assertEquals(two.id, api.bookApi.getBookSiblingNext(one.id)?.id)
        assertEquals(two.id, api.bookApi.getBookSiblingPrevious(three.id)?.id)
        assertNull(api.bookApi.getBookSiblingNext(three.id))
        assertEquals(4, api.bookApi.getLatestBooks(all).totalElements)
        assertEquals(0, api.bookApi.getDuplicateBooks(all).totalElements)
        val pages = api.bookApi.getBookPages(one.id)
        assertEquals((1..one.media.pagesCount).toList(), pages.map { it.number })
        for (page in pages) assertNotNull(ImageIO.read(api.bookApi.getPage(one.id, page.number).inputStream()))
        assertNotNull(ImageIO.read(api.bookApi.getPageThumbnail(one.id, 1).inputStream()))
        assertEquals(emptyList(), api.bookApi.getAllReadListsByBook(one.id))

        api.bookApi.markReadProgress(one.id, KomgaBookReadProgressUpdateRequest(completed = true))
        assertEquals(listOf(two.id), api.bookApi.getBooksOnDeck(listOf(library), all).content.map { it.id })
        api.bookApi.deleteReadProgress(one.id)
        assertNull(api.bookApi.getOne(one.id).readProgress)
        assertFailsWith<IllegalArgumentException> {
            api.bookApi.markReadProgress(one.id, KomgaBookReadProgressUpdateRequest(page = 99))
        }

        // Komga's own tools, which the menus leave out for local books
        assertFailsWith<UnsupportedOperationException> { api.bookApi.analyze(one.id) }
        assertFailsWith<UnsupportedOperationException> { api.bookApi.refreshMetadata(one.id) }
        api.bookApi.regenerateThumbnails(forBiggerResultOnly = false)
    }

    @Test
    fun aBooksCovers() = runBlocking {
        val book = books().first { it.name == "Bone 01" }.id
        val red = TestBooks.picture(0xFF0000)
        val own = api.bookApi.getThumbnails(book).single()

        val added = api.bookApi.uploadThumbnail(book, red, "red.png", selected = true)
        assertContentEquals(red, api.bookApi.getDefaultThumbnail(book))
        api.bookApi.selectBookThumbnail(book, own.id)
        assertEquals(own.id, api.bookApi.getThumbnails(book).single { it.selected }.id)
        api.bookApi.selectBookThumbnail(book, added.id)
        api.bookApi.deleteBookThumbnail(book, added.id)
        assertEquals(own.id, api.bookApi.getThumbnails(book).single { it.selected }.id, "its own is back")
        assertFailsWith<IllegalArgumentException> { api.bookApi.selectBookThumbnail(book, KomgaThumbnailId("none")) }
        Unit
    }

    @Test
    fun aSeries() = runBlocking {
        val bone = series().getValue("Bone").id

        assertEquals(2, api.seriesApi.getNewSeries(listOf(library), pageRequest = all).totalElements)
        api.seriesApi.getUpdatedSeries(listOf(library), pageRequest = all)
        api.seriesApi.markAsRead(bone)
        assertEquals(3, api.seriesApi.getOneSeries(bone).booksReadCount)
        assertTrue(books().filter { it.seriesId == bone }.all { it.readProgress?.page == it.media.pagesCount })
        api.seriesApi.markAsUnread(bone)
        assertEquals(3, api.seriesApi.getOneSeries(bone).booksUnreadCount)

        assertEquals(emptyList(), api.seriesApi.getAllCollectionsBySeries(bone))
        assertEquals(emptyList(), api.seriesApi.getThumbnails(bone))
        // not possible here, and said so
        assertFailsWith<UnsupportedOperationException> { api.seriesApi.analyze(bone) }
        assertFailsWith<UnsupportedOperationException> { api.seriesApi.refreshMetadata(bone) }
        val picture = TestBooks.picture(0)
        assertFailsWith<UnsupportedOperationException> { api.seriesApi.uploadThumbnail(bone, picture, "a.png", true) }
        Unit
    }

    /** As a library downloaded from Komga brings it. */
    private suspend fun showTheCoverOf(book: SeriesCover) = env.repositories.libraryRepository.let {
        it.save(it.get(library).copy(seriesCover = book))
    }

    /** Whose cover a series shows is the library's to say, as on Komga. */
    @Test
    fun aSeriesCover() = runBlocking {
        val bone = series().getValue("Bone").id
        val (one, two, three) = books().filter { it.seriesId == bone }.map { it.id }
        api.bookApi.markReadProgress(one, KomgaBookReadProgressUpdateRequest(completed = true))

        val shown = SeriesCover.entries.associateWith { rule ->
            showTheCoverOf(rule)
            val cover = api.seriesApi.getDefaultThumbnail(bone)?.toList()
            listOf(one, two, three).indexOfFirst { cover(it) == cover } + 1
        }
        assertEquals(
            mapOf(
                SeriesCover.FIRST to 1, SeriesCover.FIRST_UNREAD_OR_FIRST to 2,
                SeriesCover.FIRST_UNREAD_OR_LAST to 2, SeriesCover.LAST to 3,
            ),
            shown,
        )
        api.seriesApi.markAsRead(bone)
        showTheCoverOf(SeriesCover.FIRST_UNREAD_OR_LAST)
        assertEquals(cover(three), api.seriesApi.getDefaultThumbnail(bone)?.toList(), "all read: the last")
    }

    private suspend fun cover(book: KomgaBookId) =
        api.bookApi.getDefaultThumbnail(book)?.toList()

    @Test
    fun aBookOfText() = runBlocking {
        val book = books().first { it.name == "Alice" }.id

        val chapters = api.bookApi.getWebPubManifest(book).readingOrder
        assertEquals(2, chapters.size)
        assertTrue("The Pool of Tears" in String(api.bookApi.getBookEpubResource(book, "OEBPS/two.xhtml")))
        assertNull(api.bookApi.getReadiumProgression(book))
        val place = api.bookApi.getReadiumPositions(book).positions.last()
        api.bookApi.updateReadiumProgression(book, R2Progression(Clock.System.now(), R2Device("a", "A reader"), place))
        assertEquals(place.href, api.bookApi.getReadiumProgression(book)?.locator?.href)
        api.seriesApi.markAsRead(series().getValue("Alice").id)
        assertEquals(true, api.bookApi.getOne(book).readProgress?.completed)
    }

    @Test
    fun aLibrary() = runBlocking {
        assertEquals(listOf(library), api.libraryApi.getLibraries().map { it.id })
        assertEquals("Mine", api.libraryApi.getLibrary(library).name)
        // Komga's own tools, which the menus leave out for local libraries
        assertFailsWith<UnsupportedOperationException> { api.libraryApi.scan(library) }
        assertFailsWith<UnsupportedOperationException> { api.libraryApi.analyze(library) }
        assertFailsWith<UnsupportedOperationException> { api.libraryApi.refreshMetadata(library) }
        assertFailsWith<UnsupportedOperationException> { api.libraryApi.emptyTrash(library) }
        val change = KomgaLibraryUpdateRequest(name = "Yours")
        assertFailsWith<UnsupportedOperationException> { api.libraryApi.patchOne(library, change) }
        assertEquals(4, books().size)
    }

    /** What is only on a server is empty here, or refused; nothing brings a list down. */
    @Test
    fun whatIsOnlyOnAServer() = runBlocking {
        assertEquals(0, api.collectionsApi.getAll(pageRequest = all).totalElements)
        assertEquals(0, api.collectionsApi.getSeriesForCollection(KomgaCollectionId("c")).totalElements)
        assertNull(api.collectionsApi.getDefaultThumbnail(KomgaCollectionId("c")))
        assertEquals(emptyList(), api.collectionsApi.getThumbnails(KomgaCollectionId("c")))
        assertFailsWith<IllegalStateException> { api.collectionsApi.getOne(KomgaCollectionId("c")) }
        assertEquals(0, api.readListApi.getAll(pageRequest = all).totalElements)
        assertEquals(0, api.readListApi.getBooksForReadList(KomgaReadListId("r")).totalElements)
        assertNull(api.readListApi.getDefaultThumbnail(KomgaReadListId("r")))
        assertEquals(emptyList(), api.readListApi.getThumbnails(KomgaReadListId("r")))
        assertNull(api.readListApi.getBookSiblingNext(KomgaReadListId("r"), books().first().id))
        assertFailsWith<IllegalStateException> { api.readListApi.getOne(KomgaReadListId("r")) }
        assertEquals(1, api.userApi.getAllUsers().size)
        assertEquals(0, api.userApi.getMeAuthenticationActivity().totalElements)
        api.userApi.logout()
    }
}
