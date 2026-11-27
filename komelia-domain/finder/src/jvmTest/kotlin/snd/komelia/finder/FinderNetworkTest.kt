// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/**
 * The step 1 situations from the Find details plan ("Network and file tests"), against a fake source on this
 * machine that misbehaves on cue. Real HTTP (OkHttp), real time.
 */
class FinderNetworkTest {
    /** What the fake answers next, per path; default: a normal answer. */
    private val behaviour = mutableMapOf<String, (HttpExchange) -> Unit>()
    private val hits = AtomicInteger()
    private val lastBody = mutableMapOf<String, String>()
    private val lastQuery = mutableMapOf<String, String>()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            hits.incrementAndGet()
            // routed by the first path segment: /anilist, /mu/..., /cv/...
            val path = "/" + ex.requestURI.path.trim('/').substringBefore('/')
            lastBody[path] = ex.requestBody.readBytes().decodeToString()
            lastQuery[path] = ex.requestURI.rawQuery ?: ""
            try {
                (behaviour[path] ?: ::normal)(ex)
            } catch (_: Exception) {
                // the client gave up (timeout, cancel): nothing to answer
            } finally {
                ex.close()
            }
        }
        executor = java.util.concurrent.Executors.newCachedThreadPool()
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val client = HttpClient(OkHttp)
    private val http = SourceHttp(client, "Komalilly", timeout = 1.seconds, shortRetryLimit = 2.seconds)

    private fun aniList(gate: RequestGate = fastGate()) = AniListSource(http, gate, "$base/anilist")
    private fun mangaUpdates(gate: RequestGate = fastGate()) = MangaUpdatesSource(http, gate, "$base/mu")
    private fun comicVine(key: String? = "SECRET-KEY-123", gate: RequestGate = fastGate()) =
        ComicVineSource(http, { key }, gate, "$base/cv")

    private fun fastGate() = RequestGate(minGap = 0.seconds, perWindow = 1000, window = 1.minutes)

    @AfterTest
    fun tearDown() {
        server.stop(0)
        client.close()
    }

    // ---- the fake's answers

    private fun send(ex: HttpExchange, status: Int, body: String, type: String = "application/json; charset=utf-8",
                     headers: Map<String, String> = emptyMap()) {
        ex.responseHeaders.add("Content-Type", type)
        headers.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
        val bytes = body.toByteArray()
        ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
    }

    private fun normal(ex: HttpExchange) = when ("/" + ex.requestURI.path.trim('/').substringBefore('/')) {
        "/anilist" -> send(ex, 200, ANILIST_ANSWER)
        "/mu" -> send(ex, 200, MU_ANSWER)
        "/cv" -> send(ex, 200, CV_ANSWER)
        else -> send(ex, 404, "{}")
    }

    private fun slow(ex: HttpExchange) {
        Thread.sleep(3000)
        normal(ex)
    }

    // ---- answers read correctly

    @Test
    fun `each source's answer is read into series`() = runBlocking<Unit> {
        val a = aniList().search("Berserk").single()
        assertEquals(SourceSeries(FinderSource.ANILIST, "30002", "Berserk", listOf("ベルセルク", "Berserk Deluxe"),
            1989, null, 41, "MANGA", "https://img.anilist.co/b.jpg", "https://anilist.co/manga/30002"), a)

        val m = mangaUpdates().search("Berserk").single()
        assertEquals("Berserk", m.title)
        assertEquals("44399738948", m.id)
        assertEquals(1989, m.startYear)
        assertEquals("Manga", m.format)

        val c = comicVine().search("Saga").single()
        assertEquals(SourceSeries(FinderSource.COMICVINE, "49901", "Saga", listOf("Saga (2012)"), 2012, "Image",
            66, "Volume", "https://cv/medium.jpg", "https://comicvine.gamespot.com/saga/4050-49901/"), c)
    }

    @Test
    fun `accents, Japanese and emoji reach the source unchanged`() = runBlocking<Unit> {
        val name = "Pokémon 鬼滅の刃 🦊 & Co"
        aniList().search(name)
        val body = Json.parseToJsonElement(lastBody.getValue("/anilist")).jsonObject
        val sent = body["variables"]!!.jsonObject["search"]!!
        assertEquals(name, sent.jsonPrimitive.content)

        comicVine().search(name)
        val query = lastQuery.getValue("/cv").split("&").first { it.startsWith("query=") }.removePrefix("query=")
        assertEquals(name, URLDecoder.decode(query, Charsets.UTF_8))
    }

    // ---- connections

    @Test
    fun `no connection is a plain Offline, not a crash`() = runBlocking<Unit> {
        val closed = ComicVineSource(http, { "k" }, fastGate(), "http://127.0.0.1:1/cv")
        assertIs<SourceProblem.Offline>(runCatching { closed.search("x") }.exceptionOrNull())
        val unknown = AniListSource(http, fastGate(), "http://source.invalid/anilist")
        assertIs<SourceProblem.Offline>(runCatching { unknown.search("x") }.exceptionOrNull())
    }

    @Test
    fun `a Wi-Fi login page is treated as no connection, never as results`() = runBlocking<Unit> {
        behaviour["/mu"] = { send(it, 200, "<html><body>Please sign in to the hotel Wi-Fi</body></html>", "text/html") }
        assertIs<SourceProblem.Offline>(runCatching { mangaUpdates().search("x") }.exceptionOrNull())
        // some portals even claim to send JSON
        behaviour["/mu"] = { send(it, 200, "<html>login</html>") }
        assertIs<SourceProblem.Offline>(runCatching { mangaUpdates().search("x") }.exceptionOrNull())
    }

    @Test
    fun `a source that is very slow times out`() = runBlocking<Unit> {
        behaviour["/anilist"] = ::slow
        val took = measureTime {
            assertIs<SourceProblem.TimedOut>(runCatching { aniList().search("x") }.exceptionOrNull())
        }
        assertTrue(took < 2.5.seconds, "took $took")
    }

    @Test
    fun `server trouble is reported as such`() = runBlocking<Unit> {
        behaviour["/anilist"] = { send(it, 503, "{}") }
        val e = runCatching { aniList().search("x") }.exceptionOrNull()
        assertIs<SourceProblem.ServerDown>(e)
        assertEquals(503, e.status)
    }

    @Test
    fun `a changed answer format is an error for that source, not a crash`() = runBlocking<Unit> {
        behaviour["/cv"] = { send(it, 200, """{"status_code":1,"items":[]}""") }
        assertIs<SourceProblem.BadAnswer>(runCatching { comicVine().search("x") }.exceptionOrNull())
        behaviour["/anilist"] = { send(it, 200, "{not json") }
        assertIs<SourceProblem.BadAnswer>(runCatching { aniList().search("x") }.exceptionOrNull())
        // a result missing its name is skipped, the rest still read
        behaviour["/mu"] = { send(it, 200, """{"results":[{"record":{"series_id":1}},""" + MU_HIT + "]}") }
        assertEquals(listOf("Berserk"), mangaUpdates().search("x").map { it.title })
    }

    // ---- too many requests

    @Test
    fun `a short too-many-requests waits and tries once more`() = runBlocking<Unit> {
        var first = true
        behaviour["/anilist"] = {
            if (first) { first = false; send(it, 429, "{}", headers = mapOf("Retry-After" to "1")) } else normal(it)
        }
        assertEquals("Berserk", aniList().search("x").single().title)
        assertEquals(2, hits.get())
    }

    @Test
    fun `a long too-many-requests is reported at once and the source is left alone meanwhile`() = runBlocking<Unit> {
        val slowDown = """{"status_code":107,"error":"Rate limit exceeded"}"""
        behaviour["/cv"] = { send(it, 420, slowDown, headers = mapOf("Retry-After" to "120")) }
        val gate = fastGate()
        val e = runCatching { comicVine(gate = gate).search("x") }.exceptionOrNull()
        assertIs<SourceProblem.RateLimited>(e)
        assertEquals(120L, e.retryAfterSeconds)
        // the next search doesn't hammer it: refused without a request
        val before = hits.get()
        assertIs<SourceProblem.RateLimited>(runCatching { comicVine(gate = gate).search("y") }.exceptionOrNull())
        assertEquals(before, hits.get())
    }

    @Test
    fun `ComicVine's rate-limit code with an ordinary OK still waits, and the source is left alone meanwhile`() =
        runBlocking<Unit> {
            val slowDown = """{"status_code":107,"error":"Rate limit exceeded"}"""
            behaviour["/cv"] = { send(it, 200, slowDown) }
            val gate = fastGate()
            assertIs<SourceProblem.RateLimited>(runCatching { comicVine(gate = gate).search("x") }.exceptionOrNull())
            val before = hits.get()
            assertIs<SourceProblem.RateLimited>(runCatching { comicVine(gate = gate).search("y") }.exceptionOrNull())
            assertEquals(before, hits.get())
        }

    // ---- the ComicVine key

    @Test
    fun `a wrong key says so, and no key sends nothing`() = runBlocking<Unit> {
        behaviour["/cv"] = { send(it, 401, """{"error":"Invalid API Key","status_code":100,"results":[]}""") }
        val e = runCatching { comicVine().search("x") }.exceptionOrNull()
        assertIs<SourceProblem.BadKey>(e)
        assertFalse(e.missing)

        val before = hits.get()
        val none = runCatching { comicVine(key = " ").search("x") }.exceptionOrNull()
        assertIs<SourceProblem.BadKey>(none)
        assertTrue(none.missing)
        assertEquals(before, hits.get())
    }

    @Test
    fun `the key never appears in what a failure reports`() = runBlocking<Unit> {
        val key = "SECRET-KEY-123"
        val failures = listOf<(HttpExchange) -> Unit>(
            ::slow,
            { send(it, 500, "{}") },
            { send(it, 200, "<html/>", "text/html") },
            { send(it, 200, "{broken") },
            { send(it, 401, """{"status_code":100}""") },
        )
        for (f in failures) {
            behaviour["/cv"] = f
            val e = runCatching { comicVine(key).search("x") }.exceptionOrNull()!!
            var cause: Throwable? = e
            while (cause != null) {
                assertFalse(key in cause.toString(), "key leaked in $cause")
                cause = cause.cause
            }
        }
        val closed = ComicVineSource(http, { key }, fastGate(), "http://127.0.0.1:1/cv")
        val e = runCatching { closed.search("x") }.exceptionOrNull()!!
        assertFalse(key in e.toString() || key in (e.cause?.toString() ?: ""))
    }

    // ---- several sources together

    @Test
    fun `one source down or slow never holds up the others`() = runBlocking<Unit> {
        behaviour["/mu"] = ::slow
        behaviour["/cv"] = { send(it, 503, "{}") }
        val finder = Finder(listOf(aniList(), mangaUpdates(), comicVine()), { true }, { FinderSource.entries.toSet() })
        lateinit var results: List<SourceResult>
        val took = measureTime { results = finder.search("Berserk") }
        assertTrue(took < 2.5.seconds, "took $took")
        val bySource = results.associateBy { it.source }
        assertIs<SourceResult.Found>(bySource.getValue(FinderSource.ANILIST))
        assertIs<SourceProblem.TimedOut>((bySource.getValue(FinderSource.MANGAUPDATES) as SourceResult.Failed).problem)
        assertIs<SourceProblem.ServerDown>((bySource.getValue(FinderSource.COMICVINE) as SourceResult.Failed).problem)
    }

    @Test
    fun `switched off, nothing is sent anywhere`() = runBlocking<Unit> {
        val finder = Finder(listOf(aniList(), mangaUpdates(), comicVine()), { false }, { FinderSource.entries.toSet() })
        assertEquals(emptyList(), finder.search("Berserk"))
        assertEquals(0, hits.get())
    }

    @Test
    fun `only the chosen sources are asked`() = runBlocking<Unit> {
        val all = listOf(aniList(), mangaUpdates(), comicVine())
        val finder = Finder(all, { true }, { setOf(FinderSource.MANGAUPDATES) })
        assertEquals(listOf(FinderSource.MANGAUPDATES), finder.search("Berserk").map { it.source })
        assertEquals(1, hits.get())
    }

    @Test
    fun `cancelling a search stops it at once and nothing arrives late`() = runBlocking<Unit> {
        behaviour["/anilist"] = ::slow
        val finder = Finder(listOf(aniList()), { true }, { setOf(FinderSource.ANILIST) })
        var arrived = false
        val job = async { finder.search("x").also { arrived = true } }
        delay(200.milliseconds)
        val took = measureTime { job.cancel(); job.join() }
        assertTrue(job.isCancelled)
        assertTrue(took < 500.milliseconds, "cancel took $took")
        delay(1500.milliseconds)
        assertFalse(arrived)
    }

    @Test
    fun `results the sources mark as adult are left out unless sensitive results are shown`() = runBlocking<Unit> {
        val adult = ANILIST_ANSWER.replace(""""id":30002,""", """"id":30002,"isAdult":true,""")
        behaviour["/anilist"] = { send(it, 200, adult) }
        val mu = MU_HIT.replace(""""type":"Manga",""", """"type":"Manga","genres":[{"genre":"Smut"}],""")
        behaviour["/mu"] = { send(it, 200, """{"total_hits":1,"page":1,"per_page":10,"results":[$mu]}""") }
        var show = false
        val finder = Finder(
            listOf(aniList(), mangaUpdates()), { true }, { FinderSource.entries.toSet() }, showSensitive = { show },
        )
        val hidden = finder.search("Berserk").filterIsInstance<SourceResult.Found>()
        assertEquals(listOf(0, 0), hidden.map { it.series.size })
        show = true
        val shown = finder.search("Berserk").filterIsInstance<SourceResult.Found>()
        assertEquals(listOf(1, 1), shown.map { it.series.size }, "shown again, from the kept answers")
        assertTrue(shown.all { r -> r.series.single().sensitive })
    }

    @Test
    fun `mature alone isn't sensitive`() = runBlocking<Unit> {
        val mu = MU_HIT.replace(""""type":"Manga",""", """"type":"Manga","genres":[{"genre":"Mature"}],""")
        behaviour["/mu"] = { send(it, 200, """{"total_hits":1,"page":1,"per_page":10,"results":[$mu]}""") }
        val finder =
            Finder(listOf(mangaUpdates()), { true }, { FinderSource.entries.toSet() }, showSensitive = { false })
        val found = finder.search("Monster").single() as SourceResult.Found
        assertEquals(1, found.series.size)
    }

    // ---- covers

    private fun image(ex: HttpExchange, status: Int, bytes: ByteArray, type: String) {
        ex.responseHeaders.add("Content-Type", type)
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private suspend fun imageProblem() =
        runCatching { http.image(FinderSource.ANILIST, "$base/img/x") }.exceptionOrNull()

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3)

    @Test
    fun `a cover is fetched as it is`() = runBlocking<Unit> {
        behaviour["/img"] = { image(it, 200, jpeg, "image/jpeg") }
        assertTrue(jpeg.contentEquals(http.image(FinderSource.ANILIST, "$base/img/b.jpg")))
    }

    @Test
    fun `a dead cover link, a login page, a huge file or a slow server each say what went wrong`() = runBlocking<Unit> {
        behaviour["/img"] = { send(it, 404, "{}") }
        assertIs<SourceProblem.BadAnswer>(imageProblem())

        behaviour["/img"] = { send(it, 200, "<html>Sign in to the Wi-Fi</html>", "text/html") }
        assertIs<SourceProblem.Offline>(imageProblem())

        behaviour["/img"] = { image(it, 200, ByteArray(5000), "image/jpeg") }
        val big = runCatching { http.image(FinderSource.ANILIST, "$base/img/x", maxImageBytes = 1000) }
        assertIs<SourceProblem.BadAnswer>(big.exceptionOrNull())

        behaviour["/img"] = { Thread.sleep(3000); image(it, 200, jpeg, "image/jpeg") }
        assertIs<SourceProblem.TimedOut>(imageProblem())

        server.stop(0)
        assertIs<SourceProblem.Offline>(imageProblem())
    }

    @Test
    fun `the same search again is answered from memory`() = runBlocking<Unit> {
        val finder = Finder(listOf(aniList()), { true }, { setOf(FinderSource.ANILIST) })
        finder.search("Berserk")
        finder.search("  berserk ")
        assertEquals(1, hits.get())
        // failures aren't kept: the next try asks again
        behaviour["/anilist"] = { send(it, 503, "{}") }
        finder.forget()
        finder.search("Saga")
        finder.search("Saga")
        assertEquals(3, hits.get())
    }

    private companion object {
        const val ANILIST_ANSWER = """{"data":{"Page":{"media":[{"id":30002,"siteUrl":"https://anilist.co/manga/30002",
            "format":"MANGA","volumes":41,"countryOfOrigin":"JP","startDate":{"year":1989},
            "title":{"english":"Berserk","romaji":"Berserk","native":"ベルセルク"},"synonyms":["Berserk Deluxe"],
            "coverImage":{"large":"https://img.anilist.co/b.jpg"}}]}}}"""
        const val MU_HIT = """{"record":{"series_id":44399738948,"title":"Berserk","url":"https://www.mangaupdates.com/series/kmauz4m/berserk",
            "image":{"url":{"original":"https://cdn.mangaupdates.com/b.jpg"}},"type":"Manga","year":"1989"},"hit_title":"Berserk"}"""
        const val MU_ANSWER = """{"total_hits":1,"page":1,"per_page":10,"results":[$MU_HIT]}"""
        const val CV_ANSWER = """{"error":"OK","limit":10,"offset":0,"number_of_page_results":1,"status_code":1,
            "results":[{"id":49901,"name":"Saga","aliases":"Saga (2012)\r\n","start_year":"2012","publisher":{"name":"Image"},
            "count_of_issues":66,"image":{"small_url":"https://cv/small.jpg","medium_url":"https://cv/medium.jpg"},
            "site_detail_url":"https://comicvine.gamespot.com/saga/4050-49901/","resource_type":"volume"}]}"""
    }
}
