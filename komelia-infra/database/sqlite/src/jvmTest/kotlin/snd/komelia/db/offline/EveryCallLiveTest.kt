// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Progression
import snd.komga.client.collection.KomgaCollectionCreateRequest
import snd.komga.client.collection.KomgaCollectionQuery
import snd.komga.client.collection.KomgaCollectionUpdateRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.PatchValue
import snd.komga.client.filesystem.DirectoryRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest
import snd.komga.client.readlist.KomgaReadListCreateRequest
import snd.komga.client.readlist.KomgaReadListQuery
import snd.komga.client.readlist.KomgaReadListUpdateRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.settings.KomgaSettingsUpdateRequest
import snd.komga.client.settings.KomgaThumbnailSize
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.AllowExclude
import snd.komga.client.user.KomgaAgeRestriction
import snd.komga.client.user.KomgaSharedLibrariesUpdate
import snd.komga.client.user.KomgaUserCreateRequest
import snd.komga.client.user.KomgaUserUpdateRequest
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Every call the app makes to a Komga, made to a real one: that it is understood, does what it says, and that the
 * answer can be read. (What it does on the screen is tested elsewhere, against a stand-in; that can't tell when Komga
 * itself is asked wrongly.) Left out: turning the server off. Runs only with a throwaway server given ([LiveKomga]).
 */
class EveryCallLiveTest {
    private val live = LiveKomga.given()
    private val api get() = live!!.api
    private val all = KomgaPageRequest(unpaged = true)

    @AfterTest
    fun cleanup() {
        live?.close()
    }

    private fun live(test: suspend LiveKomga.() -> Unit) = runBlocking { live?.test() ?: Unit }

    /** A name nothing else has, of one word: Komga's search takes a name apart at its signs. */
    private val aWord = List(12) { ('a'..'z').random() }.joinToString("")

    private fun <T> new(value: T) = PatchValue.Some(value)

    private suspend fun booksOf(library: KomgaLibraryId): List<KomeliaBook> =
        api.bookApi.getBookList(allOfBooks { library { isEqualTo(library) } }, null, all).content.sortedBy { it.name }

    private suspend fun seriesOf(library: KomgaLibraryId): List<KomeliaSeries> =
        api.seriesApi.getSeriesList(allOfSeries { library { isEqualTo(library) } }, null, all).content
            .sortedBy { it.name }

    /** A library Komga has read all books of. */
    private suspend fun LiveKomga.comics(vararg books: String): KomgaLibraryId {
        val library = library("Comics") { SearchQuestions.write(it, books.toList()) }
        eventually("Komga has read the books") { booksOf(library).count { it.media.pagesCount > 0 } == books.size }
        return library
    }

    private fun picture(colour: Int): ByteArray = ByteArrayOutputStream().also { out ->
        val image = BufferedImage(40, 60, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 40) for (y in 0 until 60) image.setRGB(x, y, colour)
        ImageIO.write(image, "png", out)
    }.toByteArray()

    @Test
    fun books() = live {
        val library = comics("Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Bone/Bone 03.cbz")
        val (one, two, three) = booksOf(library)

        assertEquals(one.id, api.bookApi.getOne(one.id).id)
        assertNull(api.bookApi.getBookSiblingPrevious(one.id), "nothing before the first")
        assertEquals(two.id, api.bookApi.getBookSiblingNext(one.id)?.id)
        assertEquals(two.id, api.bookApi.getBookSiblingPrevious(three.id)?.id)
        assertNull(api.bookApi.getBookSiblingNext(three.id), "nothing after the last")
        assertTrue(api.bookApi.getLatestBooks(all).content.any { it.id == one.id })
        api.bookApi.getDuplicateBooks(all)

        val pages = api.bookApi.getBookPages(one.id)
        assertEquals((1..one.media.pagesCount).toList(), pages.map { it.number })
        for (page in pages) assertNotNull(ImageIO.read(api.bookApi.getPage(one.id, page.number).inputStream()))
        assertNotNull(ImageIO.read(api.bookApi.getPageThumbnail(one.id, 1).inputStream()))

        api.bookApi.updateMetadata(one.id, KomgaBookMetadataUpdateRequest(title = new("Out from Boneville")))
        assertEquals("Out from Boneville", api.bookApi.getOne(one.id).metadata.title)
        api.bookApi.refreshMetadata(one.id)
        api.bookApi.analyze(one.id)
        api.bookApi.regenerateThumbnails(forBiggerResultOnly = true)

        api.bookApi.markReadProgress(one.id, KomgaBookReadProgressUpdateRequest(completed = true))
        assertEquals(true, api.bookApi.getOne(one.id).readProgress?.completed)
        val onDeck = api.bookApi.getBooksOnDeck(listOf(library), all).content
        assertEquals(listOf(two.id), onDeck.map { it.id }, "the one after the book that was read")
        api.bookApi.deleteReadProgress(one.id)
        assertNull(api.bookApi.getOne(one.id).readProgress)

        api.bookApi.deleteBook(three.id)
        eventually("the deleted book is gone") { booksOf(library).none { it.id == three.id && !it.deleted } }
        assertEquals(setOf(one.id, two.id), booksOf(library).filter { !it.deleted }.map { it.id }.toSet())
    }

    @Test
    fun series() = live {
        val library = comics("Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Zot/Zot 1.cbz")
        val (bone, zot) = seriesOf(library)

        assertEquals("Bone", api.seriesApi.getOneSeries(bone.id).name)
        assertEquals(setOf(bone.id, zot.id), api.seriesApi.getNewSeries(listOf(library), pageRequest = all).ids())
        api.seriesApi.getUpdatedSeries(listOf(library), pageRequest = all)
        val inLibrary = allOfSeries { library { isEqualTo(library) } }.toSeriesCondition()
        val letters = api.seriesApi.getFirstCharacterCounts(KomgaSeriesSearch(inLibrary))
        assertEquals(mapOf("b" to 1, "z" to 1), letters?.mapKeys { it.key.lowercase() })

        val details = KomgaSeriesMetadataUpdateRequest(summary = new("Three cousins"), ageRating = new(6))
        api.seriesApi.update(bone.id, details)
        api.seriesApi.getOneSeries(bone.id).metadata.let {
            assertEquals("Three cousins" to 6, it.summary to it.ageRating)
        }
        api.seriesApi.update(bone.id, KomgaSeriesMetadataUpdateRequest(ageRating = PatchValue.None))
        assertNull(api.seriesApi.getOneSeries(bone.id).metadata.ageRating, "an emptied field is emptied")
        api.seriesApi.refreshMetadata(bone.id)
        api.seriesApi.analyze(bone.id)

        api.seriesApi.markAsRead(bone.id)
        assertEquals(2, api.seriesApi.getOneSeries(bone.id).booksReadCount)
        api.seriesApi.markAsUnread(bone.id)
        assertEquals(0, api.seriesApi.getOneSeries(bone.id).booksReadCount)

        api.seriesApi.delete(zot.id)
        eventually("the deleted series is gone") { seriesOf(library).none { it.id == zot.id && !it.deleted } }
    }

    private fun Page<KomeliaSeries>.ids() = content.map { it.id }.toSet()

    @Test
    fun collections() = live {
        val library = comics("Bone/Bone 01.cbz", "Zot/Zot 1.cbz")
        val (bone, zot) = seriesOf(library)
        val name = "Favourites $aWord"

        val made = api.collectionsApi.addOne(KomgaCollectionCreateRequest(name, true, listOf(zot.id, bone.id)))
        assertEquals(listOf(zot.id, bone.id), api.collectionsApi.getOne(made.id).seriesIds, "in the order given")
        eventually("Komga finds it by its name") {
            api.collectionsApi.getAll(name, listOf(library), all).content.map { it.id } == listOf(made.id)
        }
        assertEquals(listOf(made.id), api.collectionsApi.getAllFor(bone.id, name, all).content.map { it.id })
        assertEquals(listOf(made.id), api.seriesApi.getAllCollectionsBySeries(bone.id).map { it.id })
        val inIt = api.collectionsApi.getSeriesForCollection(made.id, pageRequest = all).content
        assertEquals(listOf(zot.id, bone.id), inIt.map { it.id })
        val none = KomgaCollectionQuery(publishers = listOf("Nobody"))
        assertEquals(0, api.collectionsApi.getSeriesForCollection(made.id, none, all).totalElements)

        api.collectionsApi.updateOne(
            made.id,
            KomgaCollectionUpdateRequest(name = new("$name 2"), ordered = new(false), seriesIds = new(listOf(bone.id)))
        )
        api.collectionsApi.getOne(made.id).let {
            assertEquals(Triple("$name 2", false, listOf(bone.id)), Triple(it.name, it.ordered, it.seriesIds))
        }
        api.collectionsApi.deleteOne(made.id)
        assertFailsWith<ClientRequestException> { api.collectionsApi.getOne(made.id) }
    }

    @Test
    fun readLists() = live {
        val library = comics("Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Zot/Zot 1.cbz")
        val (one, two, zot) = booksOf(library)
        val name = "Toread $aWord"
        val order = listOf(zot.id, one.id, two.id)

        val made = api.readListApi.addOne(KomgaReadListCreateRequest(name, "Summer", true, order))
        assertEquals("Summer" to order, api.readListApi.getOne(made.id).let { it.summary to it.bookIds })
        eventually("Komga finds it by its name") {
            api.readListApi.getAll(name, listOf(library), all).content.map { it.id } == listOf(made.id)
        }
        assertEquals(listOf(made.id), api.readListApi.getAllFor(one.id, name, all).content.map { it.id })
        assertEquals(listOf(made.id), api.bookApi.getAllReadListsByBook(one.id).map { it.id })
        assertEquals(order, api.readListApi.getBooksForReadList(made.id, pageRequest = all).content.map { it.id })
        val none = KomgaReadListQuery(tags = listOf("nothing has this"))
        assertEquals(0, api.readListApi.getBooksForReadList(made.id, none, all).totalElements)
        assertEquals(one.id, api.readListApi.getBookSiblingNext(made.id, zot.id)?.id, "next in the list")
        assertEquals(zot.id, api.readListApi.getBookSiblingPrevious(made.id, one.id)?.id)
        assertNull(api.readListApi.getBookSiblingPrevious(made.id, zot.id))
        assertNull(api.readListApi.getBookSiblingNext(made.id, two.id))

        val change = KomgaReadListUpdateRequest(name = new("$name 2"), bookIds = new(listOf(two.id)))
        api.readListApi.updateOne(made.id, change)
        api.readListApi.getOne(made.id).let {
            assertEquals(Triple("$name 2", "Summer", listOf(two.id)), Triple(it.name, it.summary, it.bookIds))
        }
        api.readListApi.deleteOne(made.id)
        assertFailsWith<ClientRequestException> { api.readListApi.getOne(made.id) }
    }

    /** One cover each is sent, looked at, chosen and taken away again. */
    @Test
    fun covers() = live {
        val library = comics("Bone/Bone 01.cbz")
        val book = booksOf(library).single().id
        val series = seriesOf(library).single().id
        val red = picture(0xFF0000)
        val blue = picture(0x0000FF)

        val own = api.bookApi.getThumbnails(book).single { it.selected }
        val ofBook = api.bookApi.uploadThumbnail(book, red, "red.png", selected = true)
        assertEquals(ofBook.id, api.bookApi.getThumbnails(book).single { it.selected }.id)
        assertContentEquals(red, api.bookApi.getThumbnail(book, ofBook.id))
        assertContentEquals(red, api.bookApi.getDefaultThumbnail(book))
        api.bookApi.selectBookThumbnail(book, own.id)
        assertEquals(own.id, api.bookApi.getThumbnails(book).single { it.selected }.id)
        api.bookApi.deleteBookThumbnail(book, ofBook.id)
        assertEquals(listOf(own.id), api.bookApi.getThumbnails(book).map { it.id })

        val first = api.seriesApi.uploadThumbnail(series, red, "red.png", selected = true)
        val second = api.seriesApi.uploadThumbnail(series, blue, "blue.png", selected = false)
        assertContentEquals(red, api.seriesApi.getDefaultThumbnail(series))
        api.seriesApi.selectThumbnail(series, second.id)
        assertEquals(second.id, api.seriesApi.getThumbnails(series).single { it.selected }.id)
        assertContentEquals(blue, api.seriesApi.getThumbnail(series, second.id))
        api.seriesApi.deleteThumbnail(series, first.id)
        assertEquals(listOf(second.id), api.seriesApi.getThumbnails(series).map { it.id })

        val collection = api.collectionsApi
            .addOne(KomgaCollectionCreateRequest("Covers ${UUID.randomUUID()}", false, listOf(series))).id
        assertNotNull(api.collectionsApi.getDefaultThumbnail(collection), "made of its series' covers")
        val ofCollection = api.collectionsApi.uploadThumbnail(collection, red, "red.png", selected = false)
        api.collectionsApi.selectThumbnail(collection, ofCollection.id)
        assertEquals(ofCollection.id, api.collectionsApi.getThumbnails(collection).single { it.selected }.id)
        assertContentEquals(red, api.collectionsApi.getThumbnail(collection, ofCollection.id))
        api.collectionsApi.deleteThumbnail(collection, ofCollection.id)
        assertEquals(emptyList(), api.collectionsApi.getThumbnails(collection))
        api.collectionsApi.deleteOne(collection)

        val list = api.readListApi
            .addOne(KomgaReadListCreateRequest("Covers ${UUID.randomUUID()}", "", false, listOf(book))).id
        assertNotNull(api.readListApi.getDefaultThumbnail(list), "made of its books' covers")
        val ofList = api.readListApi.uploadThumbnail(list, blue, "blue.png", selected = false)
        api.readListApi.selectThumbnail(list, ofList.id)
        assertEquals(ofList.id, api.readListApi.getThumbnails(list).single { it.selected }.id)
        assertContentEquals(blue, api.readListApi.getThumbnail(list, ofList.id))
        api.readListApi.deleteThumbnail(list, ofList.id)
        assertEquals(emptyList(), api.readListApi.getThumbnails(list))
        api.readListApi.deleteOne(list)
    }

    @Test
    fun aBookOfText() = live {
        val library = library("Books") { epub(it.resolve("Alice").apply { mkdirs() }.resolve("Alice.epub")) }
        eventually("Komga has read the book") { booksOf(library).any { it.media.pagesCount > 0 } }
        val book = booksOf(library).single().id

        val chapters = api.bookApi.getWebPubManifest(book).readingOrder
        assertEquals(2, chapters.size)
        val text = String(api.bookApi.getBookEpubResource(book, "OEBPS/two.xhtml"))
        assertTrue("The Pool of Tears" in text, "the chapter itself: $text")
        val places = api.bookApi.getReadiumPositions(book).positions
        assertTrue(places.isNotEmpty())

        assertNull(api.bookApi.getReadiumProgression(book), "not begun")
        val place = places.last()
        api.bookApi.updateReadiumProgression(book, R2Progression(Clock.System.now(), R2Device("test", "A test"), place))
        assertEquals(place.href, api.bookApi.getReadiumProgression(book)?.locator?.href)
        assertNotNull(api.bookApi.getOne(book).readProgress, "begun, for the lists too")
    }

    private fun epub(file: File) = ZipOutputStream(file.outputStream()).use { zip ->
        fun add(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.trimIndent().trim().toByteArray())
            zip.closeEntry()
        }

        fun chapter(name: String, title: String) = add(
            name, """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><head><title>$title</title></head>
                <body><h1>$title</h1><p>${"Curiouser and curiouser! ".repeat(200)}</p></body></html>
            """
        )
        add("mimetype", "application/epub+zip")
        add(
            "META-INF/container.xml", """
                <?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>
                <rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/>
                </rootfiles></container>
            """
        )
        add(
            "OEBPS/book.opf", """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">alice</dc:identifier>
                <dc:title>Alice</dc:title><dc:language>en</dc:language></metadata>
                <manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="one" href="one.xhtml" media-type="application/xhtml+xml"/>
                <item id="two" href="two.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="one"/><itemref idref="two"/></spine></package>
            """
        )
        add(
            "OEBPS/nav.xhtml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><title>Contents</title></head><body><nav epub:type="toc"><ol>
                <li><a href="one.xhtml">Down the Rabbit-Hole</a></li><li><a href="two.xhtml">The Pool of Tears</a></li>
                </ol></nav></body></html>
            """
        )
        chapter("OEBPS/one.xhtml", "Down the Rabbit-Hole")
        chapter("OEBPS/two.xhtml", "The Pool of Tears")
    }

    @Test
    fun libraries() = live {
        val library = comics("Bone/Bone 01.cbz")

        assertTrue(api.libraryApi.getLibraries().any { it.id == library })
        val before = api.libraryApi.getLibrary(library)
        val changed = before.copy(name = "${before.name} 2", scanPdf = !before.scanPdf)
        val change = KomgaLibraryUpdateRequest(name = changed.name, scanPdf = changed.scanPdf)
        api.libraryApi.patchOne(library, change)
        assertEquals(changed, api.libraryApi.getLibrary(library), "and nothing else")

        api.libraryApi.scan(library)
        api.libraryApi.scan(library, deep = true)
        api.libraryApi.analyze(library)
        api.libraryApi.refreshMetadata(library)
        api.libraryApi.emptyTrash(library)
        eventually("the book is still there") { booksOf(library).singleOrNull()?.deleted == false }
        assertTrue(api.tasksApi.emptyTaskQueue() >= 0)

        val folders = api.fileSystemApi.getDirectoryListing(DirectoryRequest(before.root))
        assertEquals(listOf("Bone"), folders.directories.map { it.name })
        api.libraryApi.deleteOne(library)
        assertFalse(api.libraryApi.getLibraries().any { it.id == library })
    }

    @Test
    fun users() = live {
        val library = comics("Bone/Bone 01.cbz")
        val email = "${UUID.randomUUID()}@example.org"
        val password = UUID.randomUUID().toString()

        val made = api.userApi.addUser(KomgaUserCreateRequest(email, password, setOf("USER", "PAGE_STREAMING")))
        try {
            assertTrue(api.userApi.getAllUsers().any { it.id == made.id && it.email == email })
            api.userApi.updateUser(
                made.id,
                KomgaUserUpdateRequest(
                    ageRestriction = new(KomgaAgeRestriction(12, AllowExclude.ALLOW_ONLY)),
                    labelsAllow = new(setOf("kids")), labelsExclude = new(setOf("grown-ups")),
                    roles = new(setOf("USER", "FILE_DOWNLOAD")),
                    sharedLibraries = new(KomgaSharedLibrariesUpdate(false, setOf(library))),
                )
            )
            val changed = api.userApi.getAllUsers().single { it.id == made.id }
            assertEquals(KomgaAgeRestriction(12, AllowExclude.ALLOW_ONLY), changed.ageRestriction)
            assertEquals(setOf("kids") to setOf("grown-ups"), changed.labelsAllow to changed.labelsExclude)
            assertTrue("FILE_DOWNLOAD" in changed.roles && "PAGE_STREAMING" !in changed.roles)
            assertEquals(false to setOf(library), changed.sharedAllLibraries to changed.sharedLibrariesIds)
            api.userApi.updateUser(made.id, KomgaUserUpdateRequest(ageRestriction = PatchValue.None))
            assertNull(api.userApi.getAllUsers().single { it.id == made.id }.ageRestriction, "lifted again")

            api.userApi.updatePassword(made.id, "$password-2")
            val never = assertFailsWith<ClientRequestException>("they never signed in, which the Users page expects") {
                api.userApi.getLatestAuthenticationActivityForUser(made.id)
            }
            assertEquals(HttpStatusCode.NotFound, never.response.status)
        } finally {
            api.userApi.deleteUser(made.id)
        }
        assertFalse(api.userApi.getAllUsers().any { it.id == made.id })
        val me = api.userApi.getMe()
        assertEquals(me.id, api.userApi.getMeAuthenticationActivity(KomgaPageRequest(size = 5)).content.first().userId)
        assertTrue(api.userApi.getAuthenticationActivity(KomgaPageRequest(size = 5)).content.isNotEmpty())
        assertEquals(true, api.userApi.getLatestAuthenticationActivityForUser(me.id)?.success)
    }

    @Test
    fun theServersSettingsAndNews() = live {
        val before = api.settingsApi.getSettings()
        val other = KomgaThumbnailSize.entries.first { it != before.thumbnailSize }
        try {
            api.settingsApi.updateSettings(
                KomgaSettingsUpdateRequest(
                    deleteEmptyCollections = new(!before.deleteEmptyCollections),
                    rememberMeDurationDays = new(before.rememberMeDurationDays + 1), thumbnailSize = new(other),
                )
            )
            val changed = before.copy(
                deleteEmptyCollections = !before.deleteEmptyCollections,
                rememberMeDurationDays = before.rememberMeDurationDays + 1, thumbnailSize = other,
            )
            assertEquals(changed, api.settingsApi.getSettings(), "and nothing else")
        } finally {
            api.settingsApi.updateSettings(
                KomgaSettingsUpdateRequest(
                    deleteEmptyCollections = new(before.deleteEmptyCollections),
                    rememberMeDurationDays = new(before.rememberMeDurationDays),
                    thumbnailSize = new(before.thumbnailSize),
                )
            )
        }
        assertEquals(before, api.settingsApi.getSettings())

        // Komga's own news, which it gets from its website
        val news = api.announcementsApi.getAnnouncements().items
        news.firstOrNull()?.let { newest ->
            api.announcementsApi.markAnnouncementsRead(listOf(newest.id))
            val read = api.announcementsApi.getAnnouncements().items.first { it.id == newest.id }
            assertEquals(true, read.komgaExtension?.read)
        }
    }

    @Test
    fun whatHappensThereIsHeardHere() = live {
        val library = comics("Bone/Bone 01.cbz")
        val book = booksOf(library).single().id
        signIn()
        val events = api.createSSESession()
        var heard: KomgaEvent.ReadProgressChanged? = null
        val listening = CoroutineScope(Dispatchers.Default).launch {
            heard = events.incoming.filterIsInstance<KomgaEvent.ReadProgressChanged>().first { it.bookId == book }
        }

        eventually("the page is heard of") {
            api.bookApi.markReadProgress(book, KomgaBookReadProgressUpdateRequest(page = 1))
            heard != null
        }

        listening.cancel()
        events.cancel()
    }
}
