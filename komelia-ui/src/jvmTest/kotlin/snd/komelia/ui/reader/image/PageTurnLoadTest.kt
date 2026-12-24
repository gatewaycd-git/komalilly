// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.ImageSource
import snd.komelia.image.KomeliaImage
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImage
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.vm.TestData
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage
import snd.komelia.ui.reader.image.paged.pairPages
import snd.komelia.ui.suspending
import snd.komga.client.book.KomgaBookId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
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
                ByteArray(1)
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
        // page 1 is out of range now (one behind is kept); the others go on
        assertEquals(listOf(1), stopped.toList(), "only the page no longer wanted is stopped")
    }

    @Test
    fun `turning on from a last page that is still loading, the card after it stays when the page is there`(): Unit =
        runBlocking {
            val reader = PagedReaderState(
                scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
            )
            reader.pageSpreads.value = pages.map { listOf(it) }
            readerState.booksState.value = BookState(
                TestData.book("book"), pages, null, emptyList(), TestData.book("next"), emptyList(),
            )
            // at the very moment the reader is on it (CI run 314: the card was put away right after it had come)
            val turnedOn = scope.launch(Dispatchers.Unconfined) {
                reader.currentSpreadIndex.first { it == 7 }
                reader.nextPage()
            }
            reader.onPageChange(7)
            turnedOn.join()
            assertEquals(null, arrived[8], "the page is still loading")
            assertIs<TransitionPage.BookEnd>(reader.transitionPage.value)

            repeat(200) { if (arrived[8] == null) delay(25) }
            delay(200)
            assertIs<TransitionPage.BookEnd>(reader.transitionPage.value, "it went away when the page was there")
        }

    @Test
    fun `turning the device keeps the card, going to a page puts it away`() = runBlocking {
        val scale = ScreenScaleState()
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), scale,
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        readerState.booksState.value = BookState(
            TestData.book("book"), pages, null, emptyList(), TestData.book("next"), emptyList(),
        )
        reader.onPageChange(7)
        repeat(200) { if (reader.currentSpread.value.pages.isEmpty()) delay(5) }
        reader.nextPage()
        assertIs<TransitionPage.BookEnd>(reader.transitionPage.value)

        // what the reader does when its window has another size: the pages shown are loaded again
        reader.onScaleTypeCycle()
        repeat(200) { if (arrived[8] == null) delay(25) }
        delay(200)
        assertIs<TransitionPage.BookEnd>(reader.transitionPage.value, "it is still there")

        reader.onPageChange(7)
        assertEquals(null, reader.transitionPage.value, "to the page it was on already")
    }

    @Test
    fun `a jump far ahead stops the pages no longer wanted`() = runBlocking {
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(1)
        repeat(200) { if (asked[6] == null) delay(5) }

        reader.onPageChange(6)
        repeat(200) { if (asked[8] == null) delay(5) }
        delay(100)

        // around page 2: one behind and four ahead (streaming); around page 7 only page 6 of them is still wanted
        assertEquals(setOf(1, 2, 3, 4, 5), stopped.toSet(), "the pages around page 2 stop after the jump to page 7")
    }

    @Test
    fun `on mobile data only two pages ahead are fetched`() = runBlocking {
        readerState.isMetered = { true }
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
        )
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(1)
        repeat(200) { if (asked[4] == null) delay(5) }
        delay(100)

        assertEquals(setOf(1, 2, 3, 4), asked.keys.toSet())
    }

    /** A page asked to be drawn joins [drawing]; it is drawn when the test says so. */
    private class FakePage(
        override val pageId: ReaderImage.PageId,
        private val drawing: MutableCollection<Int>,
    ) : ReaderImage {
        override val originalSize = MutableStateFlow<IntSize?>(IntSize(100, 150))
        override val displaySize = MutableStateFlow<IntSize?>(null)
        override val currentSize = MutableStateFlow<IntSize?>(null)
        override val painter = MutableStateFlow<Painter?>(null)
        override val error = MutableStateFlow<Throwable?>(null)

        /** The room it is given on the screen, and how it is zoomed there. */
        @Volatile
        var asked: Pair<IntSize, Float>? = null

        override fun requestUpdate(maxDisplaySize: IntSize, zoomFactor: Float, visibleDisplaySize: IntRect) {
            asked = maxDisplaySize to zoomFactor
            if (pageId.pageNumber !in drawing) drawing += pageId.pageNumber
        }

        override suspend fun getOriginalImageSize() = Result.success(IntSize(100, 150))
        override suspend fun getOriginalImage(): Result<KomeliaImage> = Result.failure(IllegalStateException())
        override fun close() = Unit
    }

    @Test
    fun `the page on screen is drawn before the pages ahead, and those one at a time`() = runBlocking {
        val drawing = ConcurrentLinkedQueue<Int>()
        val images = ConcurrentHashMap<Int, FakePage>()
        val factory = object : ReaderImageFactory {
            override suspend fun getImage(imageSource: ImageSource, pageId: ReaderImage.PageId): ReaderImage =
                FakePage(pageId, drawing).also { images[pageId.pageNumber] = it }
        }
        val screen = ScreenScaleState().apply { setAreaSize(IntSize(1000, 1500)) }
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState,
            BookImageLoader(MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), factory, diskCache = null),
            MutableSharedFlow(), screen,
        )
        suspend fun drawingIs(vararg pages: Int) {
            repeat(200) { if (drawing.size < pages.size) delay(10) }
            delay(150)
            assertEquals(pages.toList(), drawing.toList())
        }
        reader.pageSpreads.value = pages.map { listOf(it) }
        reader.onPageChange(1)

        drawingIs(2)
        images.getValue(2).painter.value = ColorPainter(Color.Black)
        drawingIs(2, 3)
        // one that can't be drawn doesn't hold up the next
        images.getValue(3).error.value = IllegalStateException("damaged")
        drawingIs(2, 3, 4)
        images.getValue(4).painter.value = ColorPainter(Color.Black)
        // then the one behind; pages 5 and 6 are only fetched
        drawingIs(2, 3, 4, 1)

        // a swipe pulls in page 3 as it will be: 100 x 150 on a screen of 1000 x 1500, whatever the zoom of this one
        screen.setZoom(3f)
        val beside = reader.beside(forward = true)!!
        assertEquals(listOf(3), beside.spread.pages.map { it.metadata.pageNumber })
        assertTrue(beside.spread.pages.single().imageResult != null)
        assertEquals(1f, beside.at.scale)
        assertEquals(3f, screen.transformation.value.scale)
    }

    /** Seen by the owner on a phone held upright, 23 Dec: page 2, alone and then beside page 3, was twice too big. */
    @Test
    fun `a page alone is laid out as it is with one beside it`() = runBlocking {
        val images = ConcurrentHashMap<Int, FakePage>()
        val factory = object : ReaderImageFactory {
            override suspend fun getImage(imageSource: ImageSource, pageId: ReaderImage.PageId): ReaderImage =
                FakePage(pageId, ConcurrentLinkedQueue()).also { images[pageId.pageNumber] = it }
        }
        val upright = IntSize(1000, 2000)
        val reader = PagedReaderState(
            scope, settings, AppNotifications(), readerState,
            BookImageLoader(MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), factory, diskCache = null),
            MutableSharedFlow(), ScreenScaleState().apply { setAreaSize(upright) },
        )
        reader.layout.value = PageDisplayLayout.DOUBLE_PAGES
        reader.pageSpreads.value = pairPages(pages, PageDisplayLayout.DOUBLE_PAGES, offset = false)
        reader.onPageChange(1)
        repeat(200) { if (images[2]?.asked == null) delay(20) }
        val half = IntSize(500, 2000) to 1f
        assertEquals(half, images.getValue(2).asked, "alone")

        val beside = reader.beside(forward = true)!!
        assertEquals(listOf(2, 3), beside.spread.pages.map { it.metadata.pageNumber })
        assertEquals(listOf(half, half), listOf(2, 3).map { images.getValue(it).asked })
    }

    private companion object {
        const val PAGE_TAKES_MS = 1000L
    }
}
