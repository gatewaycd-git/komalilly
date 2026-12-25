// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.epub.TtsuReaderState.TtuBookmarkData
import snd.komelia.ui.reader.epub.TtsuReaderState.TtuEpubData
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2LocatorText
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPPublication
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/** Books with chapters that aren't quite ordinary, in the text reader. */
class OddEpubsTest {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val sent = mutableListOf<R2Progression>()
    private val chapters = mutableMapOf<String, String>()
    private var contents = listOf<Pair<String, String>>()

    @AfterTest
    fun cleanup() = scope.cancel()

    private fun address(name: String) = "http://server/api/v1/books/b/resource/$name"
    private fun chapter(body: String) = "<html><head><title>t</title></head><body>$body</body></html>"

    private fun manifest(): WPPublication = Json { ignoreUnknownKeys = true }.decodeFromString(
        """{"@context":"https://readium.org/webpub-manifest/context.jsonld","metadata":{"title":"t"},"links":[],
        "images":[],"resources":[],"landmarks":[],"pageList":[],
        "readingOrder":[${chapters.keys.joinToString { """{"href":"${address(it)}","type":"application/xhtml+xml"}""" }}],
        "toc":[${contents.joinToString { (name, title) -> """{"href":"${address(name)}","title":"$title"}""" }}]}"""
    )

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when (method.name.substringBefore('-')) {
            "getWebPubManifest" -> suspending(args) { manifest() }
            "getReadiumPositions" -> suspending(args) {
                var n = 0
                R2Positions(
                    chapters.size * 10,
                    chapters.keys.flatMap { name ->
                        (0..9).map {
                            R2Locator(
                                name, "application/xhtml+xml",
                                locations = R2Location(
                                    position = ++n, progression = it / 10f,
                                    totalProgression = n / (chapters.size * 10f),
                                ),
                            )
                        }
                    },
                )
            }

            "getBookEpubResource" -> suspending(args) { chapters.getValue(args[1] as String).encodeToByteArray() }
            "updateReadiumProgression" -> {
                sent += args[1] as R2Progression
                Unit
            }

            // Komga puts in the part of the whole book by its own positions: more than nothing at the very start
            "getReadiumProgression" -> sent.lastOrNull()?.let { place ->
                val position = place.locator.locations?.position ?: 1
                val locations = place.locator.locations?.copy(totalProgression = position / (chapters.size * 10f))
                place.copy(locator = place.locator.copy(locations = locations))
            }

            else -> error("unexpected ${method.name}")
        }
    }

    private fun reader() = TtsuReaderState(
        readListApi = fake { method, _ -> error("unexpected ${method.name}") },
        bookId = KomgaBookId("b"), book = TestData.book("b"),
        bookApi = bookApi,
        notifications = AppNotifications(), markReadProgress = true, serverUrl = flowOf("http://server"),
        epubSettingsRepository = fake(), fontsRepository = fake(), windowState = fake(),
        platformType = PlatformType.DESKTOP, coroutineScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
    )

    @Suppress("UNCHECKED_CAST")
    private suspend fun <R> TtsuReaderState.call(name: String, argument: Any): R {
        val method = javaClass.declaredMethods.single { it.name.substringBefore('-') == name && it.parameterCount == 2 }
        method.isAccessible = true
        return suspendCoroutineUninterceptedOrReturn<R> {
            try {
                method.invoke(this, argument, it)
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun TtsuReaderState.open(): TtuEpubData {
        val data = call<TtuEpubData>("generateEpubHtml", "b")
        val task = javaClass.getDeclaredField("epubLoadTask").apply { isAccessible = true }.get(this)
        (task as CompletableDeferred<TtuEpubData>).complete(data)
        return data
    }

    private val text = "<p>${"word ".repeat(200)}</p>"

    @Test
    fun aBlankPage() = runBlocking {
        chapters += mapOf("a.xhtml" to chapter(text), "blank.xhtml" to chapter(""), "b.xhtml" to chapter(text))
        contents = listOf("a.xhtml" to "One")
        assertEquals(1600, reader().open().characterCount)
    }

    @Test
    fun aChapterOfBareText() = runBlocking {
        chapters += mapOf("a.xhtml" to chapter(text), "bare.xhtml" to chapter("just words"))
        contents = listOf("a.xhtml" to "One")
        assertEquals(809, reader().open().characterCount)
    }

    /** 25 Dec: the words before the place are saved with it; the first of them in the chapter opened the book there. */
    @Test
    fun thePlaceAmongParagraphsOfTheSameWords() = runBlocking {
        val same = "<p>The same words.</p>".repeat(40) // 13 characters each
        listOf("a.xhtml", "b.xhtml", "c.xhtml").forEach { chapters[it] = chapter("<p>Its heading</p>$same") }
        contents = listOf("a.xhtml" to "One")
        val reader = reader()
        reader.open()
        val length = 10 + 40 * 13L
        // the second chapter: its start, after its heading, the middle, near the end, where Komga knows no more
        // positions, and the very end, which is where the third one starts
        for (at in listOf(0L, 10, 10 + 25 * 13, 10 + 37 * 13, 10 + 39 * 13, length).map { length + it }) {
            reader.call<Any?>("putBookmark", TtuBookmarkData("b", 0.0, at, null, null, 0, 1, address("b.xhtml")))
            assertEquals(at, reader.savedPlace().exploredCharCount)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun TtsuReaderState.savedPlace(): TtuBookmarkData {
        val method = javaClass.declaredMethods.single { it.name == "getBookmark" && it.parameterCount == 1 }
        method.isAccessible = true
        return suspendCoroutineUninterceptedOrReturn { method.invoke(this, it) }
    }

    /** Opening a book saves its start as the place, without words; it opened a page further on, never at its cover. */
    @Test
    fun aBookNotBegunOpensAtItsStart() = runBlocking {
        listOf("a.xhtml", "b.xhtml").forEach { chapters[it] = chapter(text) }
        contents = listOf("a.xhtml" to "One", "b.xhtml" to "Two")
        val reader = reader()
        reader.open()
        assertEquals(0, reader.savedPlace().exploredCharCount)
        val book = TestData.book("b").let { it.copy(media = it.media.copy(mediaProfile = MediaProfile.EPUB)) }
        saveOpeningPlace(bookApi, book)
        assertEquals("a.xhtml", sent.single().locator.href)
        assertEquals(0, reader.savedPlace().exploredCharCount)
    }

    /** A place another reader saved: the part of its chapter says more than the part of the book. */
    @Test
    fun aPlaceWithoutWords() = runBlocking {
        listOf("a.xhtml", "b.xhtml").forEach { chapters[it] = chapter(text) } // 800 characters each
        contents = listOf("a.xhtml" to "One", "b.xhtml" to "Two")
        val reader = reader()
        reader.open()
        val place = R2Location(position = 16, progression = 0.55f, totalProgression = 0.8f)
        for (words in listOf(null, R2LocatorText(after = "words that aren't in it", before = "nor these")))
            for ((part, at) in listOf(0.55f to 800L + 440, null to 1280L)) {
                val locator = R2Locator("b.xhtml", "", locations = place.copy(progression = part), text = words)
                sent += R2Progression(Instant.DISTANT_PAST, R2Device("k", "Komga"), locator)
                assertEquals(at, reader.savedPlace().exploredCharCount, "part $part, words $words")
            }
    }

    /** The place in a chapter that is several files, of which the contents name the first (most are). */
    @Test
    fun thePlaceInAChapterOfSeveralFiles() = runBlocking {
        val names = listOf("a1.xhtml", "a2.xhtml", "a3.xhtml", "b.xhtml")
        names.forEach { chapters[it] = chapter(text) } // 800 characters each
        contents = listOf("a1.xhtml" to "One", "b.xhtml" to "Two")
        val reader = reader()
        reader.open()
        names.forEachIndexed { index, name ->
            reader.call<Any?>(
                "putBookmark",
                TtuBookmarkData("b", 0.0, index * 800L + 400, null, null, 0, index, address(name)),
            )
        }
        assertEquals(
            listOf("a1.xhtml 0.5 pos 6", "a2.xhtml 0.5 pos 16", "a3.xhtml 0.5 pos 26", "b.xhtml 0.5 pos 36"),
            sent.map { it.locator }.map { "${it.href} ${it.locations?.progression} pos ${it.locations?.position}" },
        )
    }
}
