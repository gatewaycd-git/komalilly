// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Turning to a page that is still being preloaded: its download goes on and the page shows when it arrives. Every
 * page turn used to cancel all the pages being loaded, the one turned to too, which then started again from nothing:
 * on a slow server, turning as soon as a page showed meant waiting the whole time for each page again.
 */
class PageTurnLoadTest {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val asked = ConcurrentHashMap<Int, AtomicInteger>()
    private val arrived = ConcurrentHashMap<Int, Long>()
    private val stopped = ConcurrentLinkedQueue<Int>()
    private val clock = TimeSource.Monotonic.markNow()

    @AfterTest
    fun cleanup() = scope.cancel()

    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getPage") -> suspending(args) {
                val page = args!![1] as Int
                asked.getOrPut(page) { AtomicInteger() }.incrementAndGet()
                try {
                    delay(PAGE_TAKES_MS)
                } catch (e: CancellationException) {
                    stopped += page
                    throw e
                }
                arrived[page] = clock.elapsedNow().inWholeMilliseconds
                ByteArray(0)
            }

            method.name.startsWith("isContentLocal") -> false
            else -> null
        }
    }
    private val settings = fake<ImageReaderSettingsRepository> { _, _ -> emptyFlow<Any>() }
    private val loader = BookImageLoader(
        MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
    )
    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    private val readerState = ReaderState(
        bookApi = bookApi,
        seriesApi = fake<KomgaSeriesApi>(),
        readListApi = fake<KomgaReadListApi>(),
        navigator = navigator,
        appNotifications = AppNotifications(),
        readerSettingsRepository = settings,
        currentBookId = MutableStateFlow(null),
        markReadProgress = false,
        stateScope = scope,
        bookSiblingsContext = BookSiblingsContext.Series,
        colorCorrectionRepository = fake<BookColorCorrectionRepository>(),
        pageChangeFlow = MutableSharedFlow(),
    )
    private val pages = (1..8).map { PageMetadata(KomgaBookId("book"), it, null) }

    @Test
    fun `the page turned to while it is preloaded is not asked for again`() = runBlocking {
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(1)
        // page 3 is being preloaded; turn to it before it has arrived
        repeat(200) { if (asked[3] == null) delay(5) }
        delay(PAGE_TAKES_MS * 6 / 10)
        val turned = clock.elapsedNow().inWholeMilliseconds
        reader.onPageChange(2)
        repeat(200) { if (arrived[3] == null) delay(25) }

        val waited = arrived.getValue(3) - turned
        assertEquals(1, asked.getValue(3).get(), "page 3 asked for again after the turn")
        assertTrue(waited < PAGE_TAKES_MS, "waited $waited ms for a page that was more than half there")
        // page 1 is out of range now (one behind and one ahead are kept); pages 2 and 3 go on
        assertEquals(listOf(1), stopped.toList(), "only the page no longer wanted is stopped")
    }

    @Test
    fun `a jump far ahead stops the pages no longer wanted`() = runBlocking {
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(1)
        repeat(200) { if (asked[4] == null) delay(5) }

        reader.onPageChange(6)
        repeat(200) { if (asked[8] == null) delay(5) }
        delay(100)

        // around page 2: one behind and two ahead (streaming); none of them is wanted around page 7
        assertEquals(setOf(1, 2, 3, 4), stopped.toSet(), "the pages around page 2 stop after the jump to page 7")
    }

    private companion object {
        const val PAGE_TAKES_MS = 1000L
    }
}
