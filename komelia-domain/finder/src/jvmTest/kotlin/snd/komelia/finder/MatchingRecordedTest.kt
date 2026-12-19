// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How often the search puts the right series first, measured on real answers from AniList, MangaUpdates and
 * ComicVine recorded on 26 November 2026 (src/jvmTest/resources/recorded; no key in them). A fake source on this
 * machine plays them back, so this runs without the internet. Target: the right series first in at least 9 cases
 * in 10, and "good match" never on a wrong one.
 */
class MatchingRecordedTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex -> ex.use { answer(it) } }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val client = HttpClient(OkHttp)
    private val http = SourceHttp(client, "Komalilly", timeout = 5.seconds)
    private fun gate() = RequestGate(minGap = 0.seconds, perWindow = 1000, window = 1.minutes)
    private val finder = Finder(
        listOf(
            AniListSource(http, gate(), "$base/anilist"),
            MangaUpdatesSource(http, gate(), "$base/mu"),
            ComicVineSource(http, { "test-key" }, gate(), "$base/cv"),
        ),
        isEnabled = { true },
        enabledSources = { FinderSource.entries.toSet() },
    )
    private val search = DetailsSearch(finder)

    @AfterTest
    fun tearDown() {
        server.stop(0)
        client.close()
    }

    /** One series as it might sit in a library, and the entries that are right for it ("source:id"). */
    private class Case(val clues: SeriesClues, vararg val right: String, val ambiguous: Boolean = false)

    private fun west(name: String, books: Int, vararg right: String, publisher: String? = null) =
        Case(SeriesClues(listOf(name), bookCount = books, publisher = publisher), *right)

    private fun manga(name: String, books: Int, vararg right: String, novels: Boolean = false) =
        Case(SeriesClues(listOf(name), bookCount = books, novels = novels), *right)

    private val cases = listOf(
        west("Saga (2012)", 54, "COMICVINE:46568"),
        west("Watchmen (1986)", 12, "COMICVINE:3622"),
        west("Watchmen", 12, "COMICVINE:3622", publisher = "DC Comics"),
        west("Y - The Last Man (2002)", 60, "COMICVINE:9419"),
        west("East of West (2013)", 45, "COMICVINE:59366"),
        west("Southern Bastards (2014)", 20, "COMICVINE:73392"),
        west("Wytches (2014)", 6, "COMICVINE:77403"),
        west("Paper Girls (2015)", 30, "COMICVINE:85128"),
        west("Monstress (2015)", 50, "COMICVINE:85776"),
        west("Bone (1991)", 55, "COMICVINE:4691"),
        west("Invincible (2003)", 144, "COMICVINE:17993"),
        west("Walking Dead, The (2003)", 193, "COMICVINE:18166"),
        west("Batman (1940)", 700, "COMICVINE:796"),
        west("20th Century Men (2022)", 6, "COMICVINE:144584"),
        west("Above Snakes (2022)", 5, "COMICVINE:144032"),
        west("Alice Cooper (2014)", 6, "COMICVINE:76737"),
        west("A Train Called Love (2015)", 10, "COMICVINE:85145"),
        // IDW's first Locke & Key series isn't among ComicVine's first 20 answers: must not be a "good match"
        Case(SeriesClues(listOf("Locke & Key"), bookCount = 37), ambiguous = true),
        manga("Berserk", 41, "ANILIST:30002", "MANGAUPDATES:51239621230"),
        manga("One Piece v01-v105", 105, "ANILIST:30013", "MANGAUPDATES:55099564912"),
        manga("Vagabond", 37, "ANILIST:30656", "MANGAUPDATES:62774509478"),
        manga("Chainsaw Man", 18, "ANILIST:105778", "MANGAUPDATES:75336092483"),
        manga("Spy x Family", 12, "ANILIST:108556", "MANGAUPDATES:67814124606"),
        manga("Solo Leveling", 10, "ANILIST:105398", "MANGAUPDATES:15180124327"),
        manga("Monster", 18, "ANILIST:30001", "MANGAUPDATES:72274276213"),
        manga("20th Century Boys", 22, "ANILIST:30003", "MANGAUPDATES:45334600346"),
        manga("Yotsuba&!", 15, "ANILIST:30104", "MANGAUPDATES:23606352927"),
        manga("Attack on Titan", 34, "ANILIST:53390", "MANGAUPDATES:23393951235"),
        manga("Frieren", 12, "ANILIST:118586", "MANGAUPDATES:66296374554"),
        manga("Mushishi", 10, "ANILIST:30418", "MANGAUPDATES:71516477271"),
        manga("Spice and Wolf", 16, "ANILIST:33299", "MANGAUPDATES:63951351680"),
        manga("Spice and Wolf", 24, "ANILIST:39115", "MANGAUPDATES:17690897220", novels = true),
    )

    @Test
    fun `the right series comes first in at least 9 cases in 10, and a good match is never wrong`() = runBlocking {
        var right = 0
        var counted = 0
        val wrongGood = mutableListOf<String>()
        val report = StringBuilder("\nFind details, recorded answers:\n")
        for (case in cases) {
            val outcome = search.search(case.clues)
            val top = outcome.matches.firstOrNull()
            val topKey = top?.let { "${it.series.source}:${it.series.id}" }
            val ok = topKey in case.right
            if (!case.ambiguous) {
                counted++
                if (ok) right++
            }
            if (top?.confidence == Confidence.GOOD && !ok) wrongGood += "${case.clues.names.first()} -> $topKey"
            report.append(
                "  ${if (case.ambiguous) "~" else if (ok) "+" else "-"} ${case.clues.names.first()}: " +
                    "${top?.series?.title} (${top?.series?.source} ${top?.series?.id}, ${top?.series?.startYear}, " +
                    "${top?.series?.publisher ?: top?.series?.format}) ${top?.confidence} score ${top?.score}; " +
                    "next: ${outcome.matches.drop(1).take(2).joinToString { brief(it) }}; " +
                    "searched ${outcome.searched}\n"
            )
        }
        report.append("  right first: $right of $counted\n")
        println(report)
        assertTrue(wrongGood.isEmpty(), "good match on a wrong series: $wrongGood\n$report")
        assertTrue(right * 10 >= counted * 9, "right first only $right of $counted$report")
    }

    @Test
    fun `a link on the series is fetched exactly and shown first`() = runBlocking {
        val clues = SeriesClues(listOf("Berserk"), links = listOf("https://anilist.co/manga/30002/Berserk"))
        val first = search.search(clues).matches.first()
        assertEquals(Confidence.LINKED, first.confidence)
        assertEquals("30002", first.series.id)

        val mu = SeriesClues(listOf("x"), links = listOf("https://www.mangaupdates.com/series/njeqwry/berserk"))
        val m = search.search(mu).matches.first()
        assertEquals(Confidence.LINKED, m.confidence)
        assertEquals("51239621230", m.series.id)
        assertTrue("Берсерк" in m.series.alternativeTitles, "MangaUpdates' other names come with the exact entry")
    }

    @Test
    fun `a pasted ComicVine link or id gives that entry only`() = runBlocking {
        val outcome = search.search(SeriesClues(listOf("Something else")), typed = "4050-46568")
        assertEquals(listOf("46568"), outcome.matches.map { it.series.id })
        assertEquals(Confidence.LINKED, outcome.matches.single().confidence)
        assertEquals(emptyList(), outcome.searched)
    }

    @Test
    fun `when nothing is a good match the main title and other names are tried too`() = runBlocking {
        val outcome = search.search(SeriesClues(listOf("Locke & Key: Welcome to Lovecraft", "Locke & Key")))
        assertEquals(listOf("Locke & Key: Welcome to Lovecraft", "Locke & Key"), outcome.searched)
    }

    @Test
    fun `AniList details give a plain summary, fitting tags, creators only and the manga direction`() = runBlocking {
        val berserk = search.search(SeriesClues(listOf("Berserk"))).matches
            .first { it.series.source == FinderSource.ANILIST }
        val d = finder.details(berserk.series)
        assertEquals("Berserk", d.title)
        assertEquals(DetailsStatus.ONGOING, d.status)
        assertTrue("Action" in d.genres && "Horror" in d.genres)
        assertTrue("Seinen" in d.tags, "a well-ranked tag: ${d.tags}")
        assertTrue(d.summary!!.startsWith("His name is Guts") && "<br>" !in d.summary!!)
        assertTrue(d.people.any { it.name == "Kentarou Miura" })
        assertTrue(d.people.none { it.role?.contains("Translator") == true }, "translators aren't creators")
        assertEquals("RIGHT_TO_LEFT", d.readingDirection)
    }

    @Test
    fun `MangaUpdates details give the status, volume count, English publisher and voted categories`() = runBlocking {
        val solo = search.search(SeriesClues(listOf("Solo Leveling"))).matches
            .first { it.series.source == FinderSource.MANGAUPDATES }
        val d = finder.details(solo.series)
        assertEquals(DetailsStatus.ENDED, d.status)
        assertEquals(15, d.totalCount)
        assertEquals("IZE Press", d.publisher)
        assertEquals("WEBTOON", d.readingDirection)
        assertTrue(d.people.any { it.name == "Chugong" && it.role == "Author" })
        assertTrue(d.tags.isNotEmpty() && d.tags.size <= 8)
    }

    @Test
    fun `ComicVine details give the HTML summary as plain text, the publisher and issues`() = runBlocking {
        val saga = search.search(SeriesClues(listOf("Saga (2012)"), bookCount = 54)).matches.first()
        val d = finder.details(saga.series)
        assertEquals("Image", d.publisher)
        assertEquals(2012, d.year)
        assertEquals(72, d.totalCount)
        val summary = d.summary!!
        assertTrue(summary.startsWith("Saga is an ongoing series") && "<" !in summary && "Brian K. Vaughan" in summary)
        // the large size, not the original: originals can be more than Komga takes as an upload
        assertTrue(d.coverUrl!!.contains("/scale_large/"), d.coverUrl)
    }

    @Test
    fun `ComicVine lists a series' books in order`() = runBlocking {
        val br = SourceSeries(FinderSource.COMICVINE, "120232", "Blade Runner 2019")
        val issues = finder.issues(br)
        assertEquals((1..12).map { "$it" }, issues.map { it.number })
        assertEquals("2019-08-01", issues.first().coverDate)
        assertTrue(issues.all { it.seriesId == "120232" && it.url != null })
    }

    @Test
    fun `ComicVine book details give plain text, the sale date, credits and covers in the large size`() =
        runBlocking {
            val issue = SourceIssue(FinderSource.COMICVINE, "713829", "120232", number = "1")
            val d = finder.issueDetails(issue)
            val summary = d.summary!!
            assertTrue(summary.startsWith("A new Blade Runner series") && "<" !in summary, summary)
            assertEquals("2019-07-17", d.releaseDate)
            assertTrue(d.people.any { it.name == "Andres Guinaldo" && it.role!!.contains("artist") })
            // main cover first, then the variants; never the multi-MB originals Komga may refuse
            assertTrue(d.covers.size >= 2, "${d.covers}")
            assertTrue(d.covers.all { "/scale_large/" in it }, "${d.covers}")
        }

    private val bladeRunner = SourceSeries(
        FinderSource.COMICVINE, "120232", "Blade Runner 2019", startYear = 2019, publisher = "Titan Comics", count = 12,
    )

    /** The user's own three books of Blade Runner 2019, as their Komga has them. */
    private val bladeRunnerBooks = listOf(
        BookClues("b1", "1", "Blade Runner 2019: Volume 1: Los Angeles", year = 2020, pages = 116),
        BookClues("b2", "2", "Blade Runner 2019: Volume 2: Off World", year = 2020, pages = 116),
        BookClues("b3", "3", "Blade Runner 2019: Volume 3: Home Again, Home Again", year = 2021, pages = 116),
    )

    @Test
    fun `collected books are matched to ComicVine's collected editions, all three good`() = runBlocking {
        val m = BookFinder(finder).match(bladeRunner, bladeRunnerBooks)
        assertTrue(m.collected)
        assertEquals(
            listOf("Los Angeles", "Off-World", "Home Again, Home Again"),
            m.matches.map { (it.candidate as BookCandidate.Collected).edition.title.substringAfter(": ") },
        )
        assertTrue(m.matches.all { it.quality == Confidence.GOOD }, "${m.matches.map { it.reasons }}")
    }

    @Test
    fun `switched to single issues, the books meet issues 1 to 3 by number only`() = runBlocking {
        val m = BookFinder(finder).match(bladeRunner, bladeRunnerBooks, collected = false)
        assertFalse(m.collected)
        assertEquals(12, m.candidates.size)
        assertEquals(listOf("1", "2", "3"), m.matches.map { it.candidate?.number })
        assertTrue(m.matches.all { it.quality == Confidence.MAYBE })
    }

    @Test
    fun `a collected edition's details come from its one issue, named after the edition`() = runBlocking {
        val bf = BookFinder(finder)
        val first = bf.match(bladeRunner, bladeRunnerBooks).matches.first().candidate!!
        val d = bf.details(first)
        assertEquals("Los Angeles", d.title)
        assertEquals("2019-11-20", d.releaseDate)
        assertTrue(d.summary!!.startsWith("The first original comic set in this iconic sci-fi world"))
        assertTrue(d.people.size >= 5)
    }

    @Test
    fun `only ComicVine knows books one by one`() {
        assertTrue(finder.knowsBooks(FinderSource.COMICVINE))
        assertFalse(finder.knowsBooks(FinderSource.ANILIST))
        assertFalse(finder.knowsBooks(FinderSource.MANGAUPDATES))
    }

    private fun brief(m: Match) = "${m.series.title}/${m.series.source}/${m.score}/n=${m.series.count}/${m.reasons}"

    // ---- the fake source: the recorded answer for each request, or an empty one

    private fun slug(q: String) = q.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private fun recorded(path: String): String? =
        javaClass.classLoader.getResource("recorded/$path.json")?.readText()

    private fun answer(ex: HttpExchange) {
        val path = ex.requestURI.path
        val body = ex.requestBody.readBytes().decodeToString()
        val query = (ex.requestURI.rawQuery ?: "").split("&").associate {
            it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), Charsets.UTF_8)
        }
        val text = when {
            path.startsWith("/anilist") -> aniListAnswer(body)
            path == "/mu/series/search" -> {
                val search = Json.parseToJsonElement(body).jsonObject["search"]!!.jsonPrimitive.content
                recorded("mangaupdates/" + slug(search)) ?: """{"results":[]}"""
            }
            path.startsWith("/mu/series/") -> path.substringAfterLast('/').let { id ->
                recorded("mangaupdates/details-$id") ?: recorded("mangaupdates/id-$id")
            }
            path.startsWith("/cv/") -> comicVineAnswer(path, query)
            else -> null
        }
        val bytes = (text ?: """{"status_code":101,"error":"Object Not Found"}""").toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(if (text == null) 404 else 200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun aniListAnswer(body: String): String {
        val vars = Json.parseToJsonElement(body).jsonObject["variables"]!!.jsonObject
        val kind = if ("description" in body) "details" else "id"
        return vars["search"]?.let { recorded("anilist/" + slug(it.jsonPrimitive.content)) }
            ?: vars["id"]?.let { recorded("anilist/$kind-" + it.jsonPrimitive.content) }
            ?: """{"data":{"Page":{"media":[]}}}"""
    }

    private fun comicVineAnswer(path: String, query: Map<String, String>): String? = when {
        path == "/cv/search/" ->
            recorded("comicvine/" + slug(query["query"] ?: "")) ?: """{"status_code":1,"results":[]}"""
        path.startsWith("/cv/volume/4050-") -> {
            val id = path.removePrefix("/cv/volume/4050-").trim('/')
            val kind = if ("description" in (query["field_list"] ?: "")) "details" else "volume"
            recorded("comicvine/$kind-$id")
        }
        path == "/cv/issues/" ->
            recorded("comicvine/issues-" + (query["filter"] ?: "").removePrefix("volume:"))
        path.startsWith("/cv/issue/4000-") -> {
            val id = path.removePrefix("/cv/issue/4000-").trim('/')
            val kind = if ("description" in (query["field_list"] ?: "")) "issue-details" else "issue"
            recorded("comicvine/$kind-$id")
        }
        else -> null
    }
}
