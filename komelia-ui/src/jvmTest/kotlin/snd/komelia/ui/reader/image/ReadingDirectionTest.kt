// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.panels.PagePanels
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.LayoutScaleType
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.PagedReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.PagedReadingDirection.RIGHT_TO_LEFT
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PageIndex
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PanelData
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PanelsPage
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The panels of a page are in the order of the reading direction, whichever way that was chosen. */
class ReadingDirectionTest {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val kept = MutableStateFlow(LEFT_TO_RIGHT)

    @AfterTest
    fun cleanup() = scope.cancel()

    private val bookApi = fake<KomgaBookApi>()
    private val settings = fake<ImageReaderSettingsRepository> { method, args ->
        when (method.name) {
            "getPagedReaderReadingDirection" -> kept
            "putPagedReaderReadingDirection" -> kept.value = args[0] as PagedReadingDirection
            "getPagedReaderDisplayLayout" -> MutableStateFlow(PageDisplayLayout.SINGLE_PAGE)
            "getPagedReaderScaleType" -> MutableStateFlow(LayoutScaleType.SCREEN)
            else -> null
        }
    }
    private val loader = BookImageLoader(
        MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
    )

    // made without its constructor: nothing here navigates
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
    private val paged = PagedReaderState(
        scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(), ScreenScaleState(),
    )
    private val panels = PanelsReaderState(
        scope, settings, AppNotifications(), readerState, loader, MutableSharedFlow(),
        PagePanels { ByteArray(0) },
        ScreenScaleState().apply {
            setAreaSize(IntSize(1000, 1000))
            setTargetSize(Size(1000f, 1000f))
        },
    )

    private val topLeft = ImageRect(20, 20, 480, 480)
    private val topRight = ImageRect(520, 20, 980, 480)
    private val bottomLeft = ImageRect(20, 520, 480, 980)
    private val bottomRight = ImageRect(520, 520, 980, 980)
    private val fromTheLeft = listOf(topLeft, topRight, bottomLeft, bottomRight)
    private val fromTheRight = listOf(topRight, topLeft, bottomRight, bottomLeft)

    private suspend fun awaitOrder(expected: List<ImageRect>) = withTimeout(5000) {
        panels.currentPage.first { it?.panelData?.panels == expected }
        panels.currentPageIndex.first { it == PageIndex(0, 0, false) }
    }

    @Test
    fun changedOnAnOpenPageItStartsAgainAtTheFirstPanelOfTheNewOrder() = runBlocking<Unit> {
        panels.initialize()
        panels.currentPage.value = PanelsPage(
            PageMetadata(KomgaBookId("book"), 1, null), null, PanelData(fromTheLeft, IntSize(1000, 1000), true)
        )
        panels.currentPageIndex.value = PageIndex(0, 2, false)

        panels.onReadingDirectionChange(RIGHT_TO_LEFT)
        awaitOrder(fromTheRight)
        panels.currentPageIndex.value = PageIndex(0, 3, true)
        panels.onReadingDirectionChange(LEFT_TO_RIGHT)
        awaitOrder(fromTheLeft)
    }

    @Test
    fun theOnePickedStaysWhenPanelsModeIsSwitchedOnAndOff() = runBlocking<Unit> {
        readerState.series.value = TestData.series("s", direction = "LEFT_TO_RIGHT")
        paged.initialize()
        assertEquals(LEFT_TO_RIGHT, paged.readingDirection.value)
        paged.onReadingDirectionChange(RIGHT_TO_LEFT)
        paged.stop()

        panels.initialize()
        assertEquals(RIGHT_TO_LEFT, panels.readingDirection.value)
        panels.onReadingDirectionChange(LEFT_TO_RIGHT)
        panels.stop()

        paged.initialize()
        assertEquals(LEFT_TO_RIGHT, paged.readingDirection.value)
    }

    @Test
    fun nothingPickedItIsTheSeriesOwnElseTheOneKept() = runBlocking<Unit> {
        kept.value = LEFT_TO_RIGHT
        readerState.series.value = TestData.series("s", direction = "RIGHT_TO_LEFT")
        panels.initialize()
        assertEquals(RIGHT_TO_LEFT, panels.readingDirection.value)
        panels.stop()

        kept.value = RIGHT_TO_LEFT
        readerState.series.value = TestData.series("s", direction = "VERTICAL")
        panels.initialize()
        assertEquals(RIGHT_TO_LEFT, panels.readingDirection.value)
    }
}
