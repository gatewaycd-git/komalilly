// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.Navigator
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.ReaderImageFactory
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LocalKeyEvents
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowHeight
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.fake
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.reader.image.BookState
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.continuous.ContinuousReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.Store
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId

/** Turning pages on a computer: the arrows at the sides, the explanation that comes once, and Gamer Mode's keys. */
@OptIn(ExperimentalTestApi::class)
class PageTurningTest {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val settings = Store(ImageReaderSettingsRepository::class.java).repo

    // the pages never arrive: which one it is is all that counts
    private val bookApi = fake<KomgaBookApi> { method, args ->
        when {
            method.name.startsWith("getPage") -> suspending(args) { awaitCancellation() }
            method.name.startsWith("isContentLocal") -> false
            else -> null
        }
    }
    private val loader = BookImageLoader(
        MutableStateFlow(bookApi), fake<KomeliaImageDecoder>(), fake<ReaderImageFactory>(), diskCache = null,
    )
    private val navigator: Navigator = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").let { field ->
        field.isAccessible = true
        val unsafe = field.get(null)
        val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
        allocate.invoke(unsafe, Navigator::class.java) as Navigator
    }
    private val pageChanges = MutableSharedFlow<Unit>()
    private val scale = ScreenScaleState()
    private val reader = ReaderState(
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
        pageChangeFlow = pageChanges,
    )
    private val paged = PagedReaderState(scope, settings, AppNotifications(), reader, loader, pageChanges, scale)
    private val continuous = ContinuousReaderState(
        scope, reader, loader, settings, AppNotifications(), fake<ReaderImageFactory>(), pageChanges, scale,
    )

    private var exits = 0
    private val hint = ReaderHint()

    @AfterTest
    fun cleanup() = scope.cancel()

    private fun pages(count: Int) = (1..count).map { PageMetadata(KomgaBookId("book"), it, null) }

    private fun ComposeUiTest.open(
        pages: Int = 8,
        at: Int = 2,
        previous: Boolean = false,
        next: Boolean = false,
        gamerMode: Boolean = false,
        platform: PlatformType = PlatformType.DESKTOP,
    ) {
        reader.readerType.value = ReaderType.PAGED
        reader.booksState.value = BookState(
            currentBook = TestData.book("book"),
            currentBookPages = pages(pages),
            previousBook = TestData.book("before").takeIf { previous },
            previousBookPages = emptyList(),
            nextBook = TestData.book("after").takeIf { next },
            nextBookPages = emptyList(),
        )
        paged.pageSpreads.value = pages(pages).map { listOf(it) }
        paged.currentSpreadIndex.value = at
        setContent {
            CompositionLocalProvider(
                LocalPlatform provides platform,
                LocalNotifications provides AppNotifications(),
                LocalKeyEvents provides MutableSharedFlow(),
                LocalWindowState provides fake<AppWindowState>(),
                LocalWindowWidth provides WindowSizeClass.FULL,
                LocalWindowHeight provides WindowSizeClass.FULL,
                LocalReaderKeys provides ReaderKeys(gamerMode),
            ) {
                Box(Modifier.size(900.dp, 600.dp).testTag("reader")) {
                    ReaderContent(
                        commonReaderState = reader,
                        pagedReaderState = paged,
                        continuousReaderState = continuous,
                        panelsReaderState = null,
                        onnxRuntimeSettingsState = null,
                        screenScaleState = scale,
                        isColorCorrectionActive = false,
                        onColorCorrectionClick = {},
                        onExit = { exits++ },
                        hint = hint,
                    )
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.mouseTo(x: Float) =
        onNodeWithTag("reader").performMouseInput { moveTo(Offset(width * x, height / 2f)) }

    private fun ComposeUiTest.isShown(text: String) =
        runCatching { onNodeWithText(text, useUnmergedTree = true).assertExists() }.isSuccess

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private val page get() = paged.currentSpreadIndex.value + 1

    @Test
    fun `the arrow on the mouse's side says what a click does and which key does the same`() = runComposeUiTest {
        open()
        assertFalse(isShown("Next page"), "nothing before the mouse moves")

        mouseTo(.9f)
        assertTrue(isShown("Next page"))
        assertTrue(isShown("→"))
        assertFalse(isShown("Previous page"))
        assertTrue(isShown("3 / 8"))

        mouseTo(.1f)
        assertTrue(isShown("Previous page"))
        assertTrue(isShown("←"))
        assertFalse(isShown("Next page"))
    }

    @Test
    fun `the arrows go when the mouse rests, and when it leaves`() = runComposeUiTest {
        open()
        mouseTo(.9f)
        mainClock.advanceTimeBy(2000)
        assertTrue(isShown("Next page"))
        mainClock.advanceTimeBy(1500)
        assertFalse(isShown("Next page"), "at rest")

        mouseTo(.8f)
        assertTrue(isShown("Next page"), "moved again")
        onNodeWithTag("reader").performMouseInput { exit() }
        mainClock.advanceTimeBy(1000)
        assertFalse(isShown("Next page"), "gone from the reader")
    }

    @Test
    fun `clicks go to the page, also where the arrows are`() = runComposeUiTest {
        open(at = 2)
        // on the arrow itself
        onNodeWithTag("reader").performMouseInput { click(Offset(width - 56f, height / 2f)) }
        waitForIdle()
        assertEquals(4, page)
        assertTrue(isShown("4 / 8"), "still shown after the click")
        onNodeWithTag("reader").performMouseInput { click(Offset(56f, height / 2f)) }
        waitForIdle()
        assertEquals(3, page)
    }

    @Test
    fun `read from right to left the sides are swapped`() = runComposeUiTest {
        paged.readingDirection.value = PagedReadingDirection.RIGHT_TO_LEFT
        open(at = 2)
        mouseTo(.1f)
        assertTrue(isShown("Next page"))
        onNodeWithTag("reader").performMouseInput { click(Offset(width * .1f, height / 2f)) }
        waitForIdle()
        assertEquals(4, page)
        mouseTo(.9f)
        assertTrue(isShown("Previous page"))
    }

    @Test
    fun `the first page of the first book has no way back`() = runComposeUiTest {
        open(at = 0)
        mouseTo(.1f)
        assertTrue(isShown("1 / 8"))
        assertFalse(isShown("Previous page"))
        assertFalse(isShown("Previous book"))
    }

    @Test
    fun `the books before and after are named`() = runComposeUiTest {
        open(pages = 1, at = 0, previous = true, next = true)
        mouseTo(.1f)
        assertTrue(isShown("Previous book"))
        mouseTo(.9f)
        assertTrue(isShown("Next book"))
    }

    @Test
    fun `the last page of the last book leads to its end`() = runComposeUiTest {
        open(at = 7)
        mouseTo(.9f)
        assertTrue(isShown("End of the book"))
    }

    @Test
    fun `a book of one page - from its end and from before it there is a way back to it`() = runComposeUiTest {
        open(pages = 1, at = 0)
        press(Key.DirectionRight)
        assertTrue(paged.transitionPage.value is PagedReaderState.TransitionPage.BookEnd)
        press(Key.DirectionLeft)
        assertEquals(null, paged.transitionPage.value)
        press(Key.DirectionLeft)
        assertTrue(paged.transitionPage.value is PagedReaderState.TransitionPage.BookStart)
        press(Key.DirectionRight)
        assertEquals(null, paged.transitionPage.value)
    }

    @Test
    fun `a finger shows no arrows`() = runComposeUiTest {
        open()
        onNodeWithTag("reader").performTouchInput { click(Offset(width * .9f, height / 2f)) }
        waitForIdle()
        assertEquals(4, page, "the tap turned the page")
        assertFalse(isShown("Next page"))
    }

    @Test
    fun `on a phone or tablet there are none at all, also with a mouse`() = runComposeUiTest {
        open(platform = PlatformType.MOBILE)
        mouseTo(.9f)
        assertFalse(isShown("Next page"))
    }

    @Test
    fun `Gamer Mode - A and D turn, and the arrow keys still do`() = runComposeUiTest {
        open(at = 2, gamerMode = true)
        press(Key.D)
        assertEquals(4, page)
        press(Key.A)
        assertEquals(3, page)
        press(Key.DirectionRight)
        assertEquals(4, page)
        mouseTo(.9f)
        assertTrue(isShown("D"))
        mouseTo(.1f)
        assertTrue(isShown("A"))
    }

    @Test
    fun `Gamer Mode - P changes the page layout, and Alt and A don't leave the book`() = runComposeUiTest {
        open(at = 2, gamerMode = true)
        val layout = paged.layout.value
        press(Key.P)
        assertTrue(paged.layout.value != layout)
        val before = page
        onRoot().performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.A) } }
        waitForIdle()
        assertEquals(0, exits)
        assertEquals(before, page)
    }

    @Test
    fun `without Gamer Mode A does nothing and D changes the page layout`() = runComposeUiTest {
        open(at = 2)
        val layout = paged.layout.value
        press(Key.A)
        assertEquals(3, page)
        press(Key.D)
        assertTrue(paged.layout.value != layout)
    }

    @Test
    fun `between two books, with no page shown, the layout and the scale can be changed`() = runComposeUiTest {
        open(at = 2)
        assertTrue(paged.currentSpread.value.pages.isEmpty())
        val (layout, scale) = paged.layout.value to paged.scaleType.value
        press(Key.D)
        press(Key.O)
        press(Key.C)
        assertTrue(paged.layout.value != layout)
        assertTrue(paged.layoutOffset.value)
        assertTrue(paged.scaleType.value != scale)
    }

    @Test
    fun `the explanation goes with a key, which doesn't turn the page as well`() = runComposeUiTest {
        open(at = 0)
        hint.show()
        waitForIdle()
        assertTrue(isShown("Click on the right of the page"))
        assertTrue(isShown("Start reading"))

        press(Key.DirectionRight)
        assertFalse(isShown("Start reading"))
        assertEquals(1, page)
        press(Key.DirectionRight)
        assertEquals(2, page, "the next one turns")
    }

    @Test
    fun `the key that opened the book doesn't take the explanation away`() = runComposeUiTest {
        open(at = 0)
        onRoot().performKeyInput { keyDown(Key.Enter) }
        hint.show()
        waitForIdle()
        onRoot().performKeyInput { keyUp(Key.Enter) }
        waitForIdle()
        assertTrue(isShown("Start reading"))
        onNodeWithText("Start reading", useUnmergedTree = true).performClick()
        waitForIdle()
        assertFalse(isShown("Start reading"))
        assertEquals(1, page)
    }

    @Test
    fun `a click anywhere takes the explanation away and doesn't turn the page`() = runComposeUiTest {
        open(at = 0)
        hint.show()
        waitForIdle()
        onNodeWithTag("reader").performMouseInput { click(Offset(width * .9f, height * .2f)) }
        waitForIdle()
        assertFalse(isShown("Start reading"))
        assertEquals(1, page)
    }

    @Test
    fun `the explanation names Gamer Mode's keys`() = runComposeUiTest {
        open(at = 0, gamerMode = true)
        hint.show()
        waitForIdle()
        assertTrue(isShown("A") && isShown("D") && isShown("Space"))
    }

    @Test
    fun `it is explained once - not with the second book, nor after a restart`() = runBlocking {
        val store = Store(CommonSettingsRepository::class.java)
        val first = PageTurning(store.repo)
        assertTrue(first.isToBeExplained())
        assertTrue(store.repo.getPageTurnHintShown().first(), "noted")
        assertFalse(first.isToBeExplained())
        assertFalse(PageTurning(store.repo).isToBeExplained())
    }

    @Test
    fun `it is explained once in a run when it can't be noted`() = runBlocking {
        val broken = fake<CommonSettingsRepository> { method, args ->
            when {
                method.name.startsWith("put") -> suspending<Unit>(args) { throw java.io.IOException("disk full") }
                else -> MutableStateFlow(false)
            }
        }
        val turning = PageTurning(broken)
        assertTrue(turning.isToBeExplained())
        assertFalse(turning.isToBeExplained())
    }
}
