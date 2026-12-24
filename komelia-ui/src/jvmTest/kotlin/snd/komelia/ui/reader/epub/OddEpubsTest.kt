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
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.book.R2Positions
import snd.komga.client.book.R2Progression
import snd.komga.client.book.WPPublication
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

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

    private fun reader() = TtsuReaderState(
        bookId = KomgaBookId("b"), book = TestData.book("b"),
        bookApi = fake<KomgaBookApi> { method, args ->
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
                                        position = ++n, progression = it / 10f, totalProgression = 0f,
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

                else -> error("unexpected ${method.name}")
            }
        },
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
