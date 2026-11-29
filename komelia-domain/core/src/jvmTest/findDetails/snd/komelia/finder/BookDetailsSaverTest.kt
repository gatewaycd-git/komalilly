// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.local.BookCopyStore
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookThumbnail
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.Page
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaSeriesId
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Find details on a series' books, against pretend books that can stop answering at any step: what's written, what's
 * put back, what the undo copy says, and that a replaced book file is never given back old details.
 */
class BookDetailsSaverTest {
    private val series = KomgaSeriesId("s1")
    private val json = Json { ignoreUnknownKeys = true }

    /** The books of one series on a pretend server. [downAfter] makes every later call fail as no connection. */
    private inner class Server {
        val metadata = mutableMapOf<String, KomgaBookMetadata>()
        val sizes = mutableMapOf<String, Long>()
        val thumbnails = mutableMapOf<String, MutableList<KomgaBookThumbnail>>()
        var calls = 0
        var downAfter = Int.MAX_VALUE
        val failWith = mutableMapOf<String, Exception>()
        /** Calls that fail only for this book ("updateMetadata|b2"). */
        val failFor = mutableSetOf<String>()

        init {
            listOf("b1", "b2").forEach { id ->
                metadata[id] = json.decodeFromString<KomgaBook>(bookJson(id)).metadata
                sizes[id] = 1000
                thumbnails[id] = mutableListOf(thumb(id, "gen-$id", selected = true))
            }
        }

        private fun thumb(book: String, tid: String, selected: Boolean) =
            KomgaBookThumbnail(KomgaThumbnailId(tid), KomgaBookId(book), "GENERATED", selected, "image/jpeg", 1, 1, 1)

        val api = Proxy.newProxyInstance(KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java)) {
                _, method, args ->
            when (val call = method.name.substringBefore('-')) {
                "toString" -> "Server"
                "hashCode" -> 0
                "equals" -> false
                "getBookList" -> {
                    calls++
                    if (calls > downAfter) throw IOException("no connection")
                    page(metadata.keys.map { book(it) })
                }
                else -> {
                    calls++
                    val book = idOf(args[0])
                    if (calls > downAfter) throw IOException("no connection")
                    failWith[call]?.let { throw it }
                    if ("$call|$book" in failFor) throw IOException("no connection")
                    answer(call, book, args)
                }
            }
        } as KomgaBookApi

        private fun answer(call: String, book: String, args: Array<Any?>): Any? = when (call) {
            "getOne" -> book(book)
            "getThumbnails" -> thumbnails.getValue(book).toList()
            "updateMetadata" -> {
                metadata[book] = applied(metadata.getValue(book), args[1] as KomgaBookMetadataUpdateRequest); Unit
            }
            "uploadThumbnail" -> {
                val list = thumbnails.getValue(book)
                val t = thumb(book, "up-$book-${list.size}", selected = true)
                list.replaceAll { it.copy(selected = false) }
                list += t
                t
            }
            "selectBookThumbnail" -> {
                val tid = idOf(args[1])
                thumbnails.getValue(book).replaceAll { it.copy(selected = it.id.value == tid) }; Unit
            }
            "deleteBookThumbnail" -> { thumbnails.getValue(book).removeAll { it.id.value == idOf(args[1]) }; Unit }
            else -> null
        }

        fun book(id: String) = KomeliaBook(
            json.decodeFromString<KomgaBook>(bookJson(id))
                .copy(metadata = metadata.getValue(id), sizeBytes = sizes.getValue(id)),
            localFileLastModified = null,
            remoteFileUnavailable = false,
        )

        @Suppress("UNCHECKED_CAST")
        private fun page(content: List<Any>): Page<Any> =
            (json.decodeFromString(Page.serializer(KomgaBook.serializer()), EMPTY_PAGE) as Page<Any>)
                .copy(content = content)

        fun selected(book: String) = thumbnails.getValue(book).single { it.selected }.id.value

        // a value-class argument reaches a proxy as its plain value
        private fun idOf(arg: Any?): String = (arg as? KomgaBookId)?.value ?: (arg as? KomgaThumbnailId)?.value
            ?: arg as String
    }

    private class MemoryStore(override val isLocal: Boolean = false) : BookCopyStore {
        var text: String? = null
        override suspend fun read(seriesId: KomgaSeriesId) = text
        override suspend fun write(seriesId: KomgaSeriesId, copy: String) { text = copy }
        override suspend fun delete(seriesId: KomgaSeriesId) { text = null }
    }

    private val server = Server()
    private val store = MemoryStore()
    private val saver = BookDetailsSaver(server.api, { store })
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0, 1, 2, 3, 4, 5, 6, 7, 8)

    private fun found(summary: String) = KomgaBookMetadataUpdateRequest(
        summary = PatchValue.Some(summary),
        releaseDate = PatchValue.Some(LocalDate(2019, 11, 20)),
        authors = PatchValue.Some(listOf(KomgaAuthor("Michael Green", "writer"))),
        links = PatchValue.Some(listOf(KomgaWebLink("ComicVine", "https://comicvine.gamespot.com/x/4000-1/"))),
    )

    private fun changes(cover: Boolean = false) = listOf(
        BookChange(KomgaBookId("b1"), found("First"), cover = jpeg.takeIf { cover }),
        BookChange(KomgaBookId("b2"), found("Second"), cover = jpeg.takeIf { cover }),
    )

    private fun save(c: List<BookChange> = changes()) = runBlocking { saver.save(series, c, "ComicVine") }

    @Test
    fun `saving writes each book's ticked fields locked, its cover, and one undo copy for all`() {
        save(changes(cover = true))
        val b1 = server.metadata.getValue("b1")
        assertEquals("First", b1.summary)
        assertEquals(LocalDate(2019, 11, 20), b1.releaseDate)
        assertTrue(b1.summaryLock && b1.releaseDateLock && b1.authorsLock && b1.linksLock)
        assertEquals("up-b2-1", server.selected("b2"))
        val undo = assertNotNull(runBlocking { saver.undoCopy(series) })
        assertEquals(listOf("b1", "b2"), undo.books.map { it.bookId })
        assertTrue(undo.books.all { it.after != null && it.newThumbnailId != null })
    }

    @Test
    fun `undo puts every book back, locks and covers included`() {
        val before = server.metadata.toMap()
        save(changes(cover = true))
        runBlocking { saver.undo(series) }
        assertEquals(before, server.metadata.toMap())
        assertEquals("gen-b1", server.selected("b1"))
        assertEquals(listOf("gen-b2"), server.thumbnails.getValue("b2").map { it.id.value })
        assertNull(store.text)
    }

    @Test
    fun `saving one book after another keeps the earlier book's undo`() {
        val before = server.metadata.toMap()
        save(changes().take(1))
        save(changes().drop(1))
        val undo = assertNotNull(runBlocking { saver.undoCopy(series) })
        assertEquals(listOf("b1", "b2"), undo.books.map { it.bookId })
        runBlocking { saver.undo(series) }
        assertEquals(before, server.metadata.toMap())
    }

    @Test
    fun `one book can be put back on its own, the others keeping their undo`() {
        val before = server.metadata.toMap()
        save(changes(cover = true))
        assertNotNull(runBlocking { saver.undoOf(series, KomgaBookId("b2")) })
        runBlocking { saver.undoBook(series, KomgaBookId("b2")) }
        assertEquals(before.getValue("b2"), server.metadata.getValue("b2"))
        assertEquals(listOf("gen-b2"), server.thumbnails.getValue("b2").map { it.id.value })
        assertEquals("First", server.metadata.getValue("b1").summary)
        assertNull(runBlocking { saver.undoOf(series, KomgaBookId("b2")) })
        runBlocking { saver.undoBook(series, KomgaBookId("b1")) }
        assertEquals(before, server.metadata.toMap())
        assertNull(store.text)
        assertFailsWith<DetailsSaveProblem.NothingToUndo> { runBlocking { saver.undoBook(series, KomgaBookId("b1")) } }
    }

    @Test
    fun `a book saved twice goes back to what it had before the first save`() {
        val before = server.metadata.getValue("b1")
        save(listOf(BookChange(KomgaBookId("b1"), found("First"), cover = jpeg)))
        save(
            listOf(
                BookChange(
                    KomgaBookId("b1"),
                    KomgaBookMetadataUpdateRequest(summary = PatchValue.Some("Again"), isbn = PatchValue.Some("123")),
                    cover = jpeg,
                ),
            ),
        )
        assertEquals("Again", server.metadata.getValue("b1").summary)
        runBlocking { saver.undoBook(series, KomgaBookId("b1")) }
        assertEquals(before, server.metadata.getValue("b1"))
        assertEquals("gen-b1", server.selected("b1"))
    }

    @Test
    fun `a failed later save leaves the earlier books and their undo as they were`() {
        save(changes().take(1))
        val earlier = store.text
        server.failFor += "updateMetadata|b2"
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> { save(changes().drop(1)) }
        assertEquals("First", server.metadata.getValue("b1").summary)
        assertEquals(earlier, store.text)
    }

    @Test
    fun `the series' Undo puts its books back first, then the series`() {
        val before = server.metadata.toMap()
        save(changes(cover = true))
        var seriesBack = false
        runBlocking { saver.undoWithSeries(series) { seriesBack = true } }
        assertTrue(seriesBack)
        assertEquals(before, server.metadata.toMap())
        assertEquals("gen-b1", server.selected("b1"))
        assertNull(store.text)
    }

    @Test
    fun `the series' Undo with no books saved just puts the series back`() {
        var seriesBack = false
        runBlocking { saver.undoWithSeries(series) { seriesBack = true } }
        assertTrue(seriesBack)
    }

    @Test
    fun `books that can't be put back leave the series alone and keep their undo`() {
        save()
        val copy = store.text
        server.downAfter = server.calls
        var seriesBack = false
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> {
            runBlocking { saver.undoWithSeries(series) { seriesBack = true } }
        }
        assertTrue(!seriesBack)
        assertEquals(copy, store.text)
        assertEquals("First", server.metadata.getValue("b1").summary)
    }

    @Test
    fun `a book changed on the server since the comparison stops the save before anything is written`() {
        val seen = server.metadata.getValue("b2")
        server.metadata["b2"] = seen.copy(summary = "edited meanwhile")
        val c = changes().mapIndexed { i, ch -> if (i == 1) ch.copy(seen = seen) else ch }
        assertFailsWith<DetailsSaveProblem.ChangedOnServer> { save(c) }
        assertEquals("", server.metadata.getValue("b1").summary)
        assertNull(store.text)
    }

    @Test
    fun `a failure on the second book puts the first back and leaves no undo copy`() {
        val before = server.metadata.getValue("b1")
        server.failFor += "updateMetadata|b2"
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> { save(changes(cover = true)) }
        assertEquals(before, server.metadata.getValue("b1"))
        assertEquals(listOf("gen-b1"), server.thumbnails.getValue("b1").map { it.id.value })
        assertNull(store.text)
    }

    @Test
    fun `the server gone halfway is reported as partly saved, and undo puts it right once it's back`() {
        val before = server.metadata.toMap()
        server.downAfter = 6 // 4 reads, then the first book (update, read back): the second book finds it gone
        assertFailsWith<DetailsSaveProblem.PartlySaved> { save() }
        assertNotNull(store.text)
        server.downAfter = Int.MAX_VALUE
        runBlocking { saver.undo(series) }
        assertEquals(before, server.metadata.toMap())
    }

    @Test
    fun `a replaced book file is left alone by undo and counted by the check`() {
        save()
        server.sizes["b2"] = 2000
        val check = runBlocking { saver.checkUndo(series) }
        assertEquals(1, check.changedBooks)
        runBlocking { saver.undo(series) }
        assertEquals("", server.metadata.getValue("b1").summary)
        assertEquals("Second", server.metadata.getValue("b2").summary)
    }

    @Test
    fun `a cover over Komga's upload limit is refused with its code and nothing is half-applied`() {
        val before = server.metadata.toMap()
        server.failWith["uploadThumbnail"] = httpError(413)
        val e = assertFailsWith<DetailsSaveProblem.Refused> { save(changes(cover = true)) }
        assertEquals(413, e.status)
        assertEquals(before, server.metadata.toMap())
        assertNull(store.text)
    }

    @Test
    fun `on a local book a failure is a file that can't be written, not a server`() {
        val local = MemoryStore(isLocal = true)
        val localSaver = BookDetailsSaver(server.api, { local })
        server.failFor += "updateMetadata|b1"
        assertFailsWith<DetailsSaveProblem.CantWrite> {
            runBlocking { localSaver.save(series, changes(), "ComicVine") }
        }
    }

    /** A real error answer with [status] from an HTTP server, as the Komga client reports it. */
    private fun httpError(status: Int): Exception {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { it.sendResponseHeaders(status, -1); it.close() }
        http.start()
        try {
            return HttpClient(OkHttp) { expectSuccess = true }.use { client ->
                runBlocking { runCatching { client.get("http://127.0.0.1:${http.address.port}/") } }
                    .exceptionOrNull() as Exception
            }
        } finally {
            http.stop(0)
        }
    }

    private fun applied(m: KomgaBookMetadata, r: KomgaBookMetadataUpdateRequest): KomgaBookMetadata {
        fun <T> PatchValue<T>.or(current: T, cleared: T): T = when (this) {
            is PatchValue.Some -> value
            PatchValue.None -> cleared
            else -> current
        }
        return m.copy(
            title = r.title.or(m.title, m.title), titleLock = r.titleLock.or(m.titleLock, false),
            summary = r.summary.or(m.summary, ""), summaryLock = r.summaryLock.or(m.summaryLock, false),
            releaseDate = r.releaseDate.or(m.releaseDate, null),
            releaseDateLock = r.releaseDateLock.or(m.releaseDateLock, false),
            authors = r.authors.or(m.authors, emptyList()), authorsLock = r.authorsLock.or(m.authorsLock, false),
            tags = r.tags.or(m.tags, emptyList()), tagsLock = r.tagsLock.or(m.tagsLock, false),
            isbn = r.isbn.or(m.isbn, ""), isbnLock = r.isbnLock.or(m.isbnLock, false),
            links = r.links.or(m.links, emptyList()), linksLock = r.linksLock.or(m.linksLock, false),
        )
    }

    private fun bookJson(id: String) = """
        {"id":"$id","seriesId":"s1","seriesTitle":"Blade Runner 2019","libraryId":"l1","name":"Volume $id",
        "url":"/comics/Blade Runner 2019/$id.cbz","number":1,
        "created":"$DATE","lastModified":"$DATE","fileLastModified":"$DATE","sizeBytes":1000,"size":"1 KiB",
        "media":{"status":"READY","mediaType":"application/zip","pagesCount":10,"comment":"",
        "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"DIVINA"},
        "metadata":{"title":"Volume $id","titleLock":false,"summary":"","summaryLock":false,
        "number":"1","numberLock":false,"numberSort":1.0,"numberSortLock":false,
        "releaseDate":null,"releaseDateLock":false,"authors":[],"authorsLock":false,"tags":[],"tagsLock":false,
        "isbn":"","isbnLock":false,"links":[],"linksLock":false,"created":"$DATE","lastModified":"$DATE"},
        "readProgress":null,"deleted":false,"fileHash":"","oneshot":false}
    """.trimIndent()

    private companion object {
        const val DATE = "2026-11-27T08:00:00Z"
        const val EMPTY_PAGE = """{"content":[],"pageable":{"sort":{"sorted":false,"unsorted":true,"empty":true},
            "offset":0,"pageNumber":0,"pageSize":1,"paged":false,"unpaged":true},"totalElements":0,"totalPages":1,
            "last":true,"number":0,"sort":{"sorted":false,"unsorted":true,"empty":true},"first":true,
            "numberOfElements":0,"size":0,"empty":true}"""
    }
}
