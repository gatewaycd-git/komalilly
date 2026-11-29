// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus
import snd.komga.client.series.KomgaSeriesThumbnail
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.IOException
import java.net.InetSocketAddress
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Find details on a Komga series, against a pretend Komga that can stop answering at any step: what's written,
 * what's put back, and what the copies on the device say.
 */
class KomgaSeriesDetailsTest {
    private val id = KomgaSeriesId("s1")
    private val json = Json { ignoreUnknownKeys = true }

    /** One series on a pretend server. [down] makes every call after [downAfter] calls fail as no connection. */
    private inner class Server {
        var metadata: KomgaSeriesMetadata = json.decodeFromString<KomgaSeries>(SERIES).metadata
        val thumbnails = mutableListOf(thumb("generated", selected = true))
        var calls = 0
        var downAfter = Int.MAX_VALUE
        var failing = mutableSetOf<String>()
        /** Calls that fail with this exception instead (a real HTTP refusal, say). */
        val failWith = mutableMapOf<String, Exception>()

        private fun thumb(tid: String, selected: Boolean) =
            KomgaSeriesThumbnail(KomgaThumbnailId(tid), id, "GENERATED", selected, "image/jpeg", 1, 1, 1)

        val api = Proxy.newProxyInstance(KomgaSeriesApi::class.java.classLoader, arrayOf(KomgaSeriesApi::class.java)) {
                _, method, args ->
            when (val call = method.name.substringBefore('-')) {
                "toString" -> "Server"
                "hashCode" -> 0
                "equals" -> false
                else -> {
                    calls++
                    if (calls > downAfter || call in failing) throw IOException("no connection")
                    failWith[call]?.let { throw it }
                    answer(call, args)
                }
            }
        } as KomgaSeriesApi

        private fun answer(call: String, args: Array<Any?>): Any? = when (call) {
            "getOneSeries" -> KomeliaSeries(json.decodeFromString<KomgaSeries>(SERIES).copy(metadata = metadata), null)
            "getThumbnails" -> thumbnails.toList()
            "update" -> { metadata = applied(metadata, args[1] as KomgaSeriesMetadataUpdateRequest); Unit }
            "uploadThumbnail" -> {
                val t = thumb("up${thumbnails.size}", selected = true)
                thumbnails.replaceAll { it.copy(selected = false) }
                thumbnails += t
                t
            }
            "selectThumbnail" -> {
                val tid = idOf(args[1])
                thumbnails.replaceAll { it.copy(selected = it.id.value == tid) }
                Unit
            }
            "deleteThumbnail" -> { thumbnails.removeAll { it.id.value == idOf(args[1]) }; Unit }
            else -> null
        }

        fun selected() = thumbnails.single { it.selected }.id.value

        // a value-class argument reaches a proxy as its plain value
        private fun idOf(arg: Any?): String = (arg as? KomgaThumbnailId)?.value ?: arg as String
    }

    private val noBooks = Proxy.newProxyInstance(
        KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java),
    ) { _, _, _ -> null } as KomgaBookApi

    private class Copies : FindDetailsCopiesRepository {
        val rows = mutableMapOf<String, String>()
        override suspend fun get(server: String, seriesId: String, kind: String) = rows["$server|$seriesId|$kind"]
        override suspend fun put(server: String, seriesId: String, kind: String, copy: String) {
            rows["$server|$seriesId|$kind"] = copy
        }
        override suspend fun delete(server: String, seriesId: String, kind: String) {
            rows.remove("$server|$seriesId|$kind")
        }
    }

    private val server = Server()
    private val copies = Copies()
    private val details = KomgaSeriesDetails(server.api, noBooks, copies, server = { "https://komga.example" })
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2)

    private fun found() = KomgaSeriesMetadataUpdateRequest(
        summary = PatchValue.Some("Three cousins lost in a valley."),
        publisher = PatchValue.Some("Cartoon Books"),
        status = PatchValue.Some(KomgaSeriesStatus.ENDED),
        links = PatchValue.Some(listOf(KomgaWebLink("AniList", "https://anilist.co/manga/30002"))),
    )

    private fun save(request: KomgaSeriesMetadataUpdateRequest = found(), cover: ByteArray? = null) = runBlocking {
        details.save(id, request, cover, "AniList", "https://anilist.co/manga/30002", seen = server.metadata)
    }

    @Test
    fun `saving writes the ticked fields locked, uploads the cover and keeps an undo copy on the device`() {
        save(cover = jpeg)
        assertEquals("Cartoon Books", server.metadata.publisher)
        assertTrue(server.metadata.publisherLock && server.metadata.summaryLock && server.metadata.statusLock)
        assertFalse(server.metadata.titleLock, "fields that weren't ticked stay as they were")
        assertEquals("up1", server.selected())
        val undo = runBlocking { details.undoCopy(id) }
        assertNotNull(undo)
        assertEquals("generated", undo.cover?.previousThumbnailId)
        assertEquals(1, copies.rows.keys.count { it.endsWith("|undo") })
    }

    @Test
    fun `undo puts the fields, their locks and the old cover back`() {
        val before = server.metadata
        save(cover = jpeg)
        runBlocking { details.undo(id) }
        assertEquals(before, server.metadata)
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value }, "the uploaded cover is removed")
        assertEquals("generated", server.selected())
        assertTrue(copies.rows.isEmpty(), "the first save undone: nothing left to undo or restore")
    }

    @Test
    fun `changed on the server since the comparison, nothing is written`() {
        val seen = server.metadata
        server.metadata = server.metadata.copy(summary = "Someone else's words")
        assertFailsWith<DetailsSaveProblem.ChangedOnServer> {
            runBlocking { details.save(id, found(), jpeg, "AniList", null, seen = seen) }
        }
        assertEquals("Someone else's words", server.metadata.summary)
        assertEquals(1, server.thumbnails.size)
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `server down before saving, nothing is written`() {
        server.downAfter = 0
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> { save(cover = jpeg) }
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `a failure after the cover went up puts it back and leaves no undo copy`() {
        val before = server.metadata
        server.failing += "update"
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> { save(cover = jpeg) }
        assertEquals(before, server.metadata)
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value })
        assertEquals("generated", server.selected())
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `the server gone halfway is reported as partly saved, and undo puts it right once it's back`() {
        val before = server.metadata
        // getOneSeries, getThumbnails, uploadThumbnail answer; then nothing does
        server.downAfter = 3
        assertFailsWith<DetailsSaveProblem.PartlySaved> { save(cover = jpeg) }
        assertNotNull(runBlocking { details.undoCopy(id) }, "the undo copy is kept")
        assertEquals("up1", server.selected(), "the cover did go up")

        server.downAfter = Int.MAX_VALUE
        runBlocking { details.undo(id) }
        assertEquals(before, server.metadata)
        assertEquals("generated", server.selected())
        assertEquals(1, server.thumbnails.size)
    }

    @Test
    fun `restore default goes back to before the first save and removes every cover Find details uploaded`() {
        val before = server.metadata
        save(cover = jpeg)
        save(
            request = KomgaSeriesMetadataUpdateRequest(
                publisher = PatchValue.Some("Scholastic"),
                tags = PatchValue.Some(listOf("all ages")),
            ),
            cover = jpeg,
        )
        val original = runBlocking { details.originalCopy(id) }!!
        assertEquals(2, original.addedCoverIds.size)
        runBlocking { details.restoreOriginal(id) }
        assertEquals(before, server.metadata)
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value })
        assertEquals("generated", server.selected())
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `undo asks first when a saved field was changed since`() {
        save()
        server.metadata = server.metadata.copy(summary = "Edited later")
        val check = runBlocking { details.checkUndo(id) }
        assertEquals(listOf("summary"), check.changedFields)
    }

    @Test
    fun `copies are kept per server`() {
        save()
        val other = KomgaSeriesDetails(server.api, noBooks, copies, server = { "https://other.example" })
        assertNull(runBlocking { other.undoCopy(id) })
    }

    /** A real "403 Forbidden" from an HTTP server, as the Komga client reports it. */
    private fun forbidden(): Exception = httpError(403)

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

    @Test
    fun `no longer an admin, the save is refused and nothing is half-applied`() {
        val before = server.metadata
        server.failWith["update"] = forbidden()
        assertFailsWith<DetailsSaveProblem.NotAllowed> { save(cover = jpeg) }
        assertEquals(before, server.metadata)
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value })
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `a cover over Komga's upload limit is reported as refused, not as the server being down`() {
        // Komga's own answer to a cover bigger than it takes (found on the TCL with a ComicVine original)
        val before = server.metadata
        server.failWith["uploadThumbnail"] = httpError(413)
        val refused = assertFailsWith<DetailsSaveProblem.Refused> { save(cover = jpeg) }
        assertEquals(413, refused.status)
        assertEquals(before, server.metadata)
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value })
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `a field Komga turns down is reported as refused and nothing is half-applied`() {
        val before = server.metadata
        server.failWith["update"] = httpError(400)
        assertEquals(400, assertFailsWith<DetailsSaveProblem.Refused> { save(cover = jpeg) }.status)
        assertEquals(before, server.metadata)
        assertEquals("generated", server.selected())
        assertEquals(listOf("generated"), server.thumbnails.map { it.id.value })
        assertTrue(copies.rows.isEmpty())
    }

    @Test
    fun `undo with the server down says so and keeps the undo copy for later`() {
        val before = server.metadata
        save(cover = jpeg)
        server.downAfter = server.calls
        assertFailsWith<DetailsSaveProblem.ServerUnreachable> { runBlocking { details.undo(id) } }
        assertNotNull(runBlocking { details.undoCopy(id) })
        server.downAfter = Int.MAX_VALUE
        runBlocking { details.undo(id) }
        assertEquals(before, server.metadata)
    }

    @Test
    fun `two saves at once are applied one after the other, never mixed`() {
        val before = server.metadata
        runBlocking {
            val a = async(Dispatchers.Default) {
                details.save(id, found(), null, "AniList", null, seen = null)
            }
            val b = async(Dispatchers.Default) {
                details.save(
                    id, KomgaSeriesMetadataUpdateRequest(publisher = PatchValue.Some("Scholastic")), null,
                    "MangaUpdates", null, seen = null,
                )
            }
            a.await(); b.await()
        }
        val undo = runBlocking { details.undoCopy(id) }!!
        // the later save's undo copy starts from the earlier save's result
        assertEquals(undo.source == "MangaUpdates", undo.fields == listOf("publisher"))
        runBlocking { details.restoreOriginal(id) }
        assertEquals(before, server.metadata)
    }

    /** What Komga does with an update: each field given is set, each lock given is set. */
    private fun applied(m: KomgaSeriesMetadata, r: KomgaSeriesMetadataUpdateRequest): KomgaSeriesMetadata {
        fun <T> PatchValue<T>.or(current: T, cleared: T): T = when (this) {
            is PatchValue.Some -> value
            PatchValue.None -> cleared
            PatchValue.Unset -> current
        }
        return m.copy(
            title = r.title.or(m.title, m.title), titleLock = r.titleLock.or(m.titleLock, false),
            summary = r.summary.or(m.summary, ""), summaryLock = r.summaryLock.or(m.summaryLock, false),
            status = r.status.or(m.status, m.status), statusLock = r.statusLock.or(m.statusLock, false),
            readingDirection = r.readingDirection.or(m.readingDirection, null),
            readingDirectionLock = r.readingDirectionLock.or(m.readingDirectionLock, false),
            publisher = r.publisher.or(m.publisher, ""), publisherLock = r.publisherLock.or(m.publisherLock, false),
            genres = r.genres.or(m.genres, emptyList()), genresLock = r.genresLock.or(m.genresLock, false),
            tags = r.tags.or(m.tags, emptyList()), tagsLock = r.tagsLock.or(m.tagsLock, false),
            totalBookCount = r.totalBookCount.or(m.totalBookCount, null),
            totalBookCountLock = r.totalBookCountLock.or(m.totalBookCountLock, false),
            alternateTitles = r.alternateTitles.or(m.alternateTitles, emptyList()),
            alternateTitlesLock = r.alternateTitlesLock.or(m.alternateTitlesLock, false),
            links = r.links.or(m.links, emptyList()), linksLock = r.linksLock.or(m.linksLock, false),
        )
    }

    private companion object {
        const val DATE = "2026-01-01T00:00:00Z"
        const val SERIES = """
            {"id":"s1","libraryId":"l1","name":"Bone","url":"/comics/Bone","created":"$DATE","lastModified":"$DATE",
            "fileLastModified":"$DATE","booksCount":2,"booksReadCount":0,"booksUnreadCount":2,"booksInProgressCount":0,
            "metadata":{"status":"ONGOING","statusLock":false,"title":"Bone","titleLock":false,
            "titleSort":"Bone","titleSortLock":false,"summary":"","summaryLock":false,
            "readingDirection":"LEFT_TO_RIGHT","readingDirectionLock":false,"publisher":"","publisherLock":false,
            "ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],
            "genresLock":false,"tags":[],"tagsLock":false,"totalBookCount":null,"totalBookCountLock":false,
            "sharingLabels":[],"sharingLabelsLock":false,"links":[],"linksLock":false,"alternateTitles":[],
            "alternateTitlesLock":false,"created":"$DATE","lastModified":"$DATE"},
            "booksMetadata":{"authors":[],"tags":[],"releaseDate":null,"summary":"","summaryNumber":"",
            "created":"$DATE","lastModified":"$DATE"},
            "deleted":false,"oneshot":false}
        """
    }
}
