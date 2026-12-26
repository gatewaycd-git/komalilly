// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookEnd
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookStart

/**
 * Swiping to turn the page (the owner, 23 Dec: "maybe it has to be in too tight an area or too short a swipe"). The
 * reader is 900 x 600 dp here, one pixel to the dp.
 */
@OptIn(ExperimentalTestApi::class)
class PageSwipeTest {
    private val reader = ReaderInTest()

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.open(at: Int = 2, pages: Int = 8, next: Boolean = false) =
        reader.open(this, pages = pages, at = at, next = next, platform = PlatformType.MOBILE)

    /** A finger that goes [x] and [y] far in [ms], and is lifted unless [lift] is off. */
    private fun ComposeUiTest.swipe(x: Float, y: Float = 0f, ms: Long = 200, lift: Boolean = true) {
        touch {
            down(center)
            go(x, y, ms)
            if (lift) up()
        }
        if (lift) waitForIdle()
    }

    private fun ComposeUiTest.touch(what: TouchInjectionScope.() -> Unit) {
        onNodeWithTag("reader").performTouchInput(what)
    }

    private fun TouchInjectionScope.go(x: Float, y: Float = 0f, ms: Long = 200) {
        val steps = (ms / 16).toInt().coerceAtLeast(1)
        repeat(steps) { moveBy(Offset(x / steps, y / steps), ms / steps) }
    }

    /** Opens the page after [at], which is still being downloaded, and waits until it says so. */
    private fun ComposeUiTest.openLoading(at: Int = 2) {
        open(at = at - 1)
        reader.paged.onPageChange(at)
        waitUntil(timeoutMillis = 5_000) { runCatching { placeholder() }.isSuccess }
    }

    private fun ComposeUiTest.placeholder(): Int {
        val bounds = onNodeWithText("Downloading", substring = true).fetchSemanticsNode().positionInRoot
        return bounds.x.roundToInt()
    }

    /** Seen on a phone that stuttered, 23 Dec: Android can tell only where the finger went down and was lifted. */
    @Test
    fun `a swipe turns the page also when nothing is heard of the way between its ends`() = runComposeUiTest {
        fun ends(by: Offset) {
            touch {
                down(center)
                updatePointerTo(0, center + by)
                up()
            }
            waitForIdle()
        }
        open(at = 2)
        ends(Offset(-200f, 0f))
        assertEquals(4, reader.page)
        ends(Offset(200f, 40f))
        assertEquals(3, reader.page)
        ends(Offset(60f, 200f))
        assertEquals(3, reader.page, "down the page is no swipe to turn it")
    }

    @Test
    fun `a quick swipe turns the page, either way`() = runComposeUiTest {
        open(at = 2)
        swipe(-200f)
        assertEquals(4, reader.page)
        swipe(200f)
        assertEquals(3, reader.page)
    }

    @Test
    fun `a slow swipe turns it too, there is no time limit`() = runComposeUiTest {
        open(at = 2)
        swipe(-300f, ms = 3000)
        assertEquals(4, reader.page)
    }

    @Test
    fun `the distance is the same on every screen, not a share of the width`() = runComposeUiTest {
        open(at = 2)
        swipe(-50f, ms = 1000)
        assertEquals(4, reader.page)
        swipe(-30f, ms = 1000)
        assertEquals(4, reader.page, "too short, and no flick")
    }

    @Test
    fun `a flick is enough`() = runComposeUiTest {
        open(at = 2)
        swipe(-28f, ms = 48)
        assertEquals(4, reader.page)
    }

    @Test
    fun `it may go askew, up to 45 degrees`() = runComposeUiTest {
        open(at = 2)
        swipe(-200f, y = 180f, ms = 300)
        assertEquals(4, reader.page)
        swipe(-150f, y = 250f, ms = 300)
        assertEquals(4, reader.page, "rather up and down")
    }

    @Test
    fun `a finger that comes back turns nothing`() = runComposeUiTest {
        open(at = 2)
        touch {
            down(center)
            go(-300f, ms = 500)
            go(290f, ms = 500)
            up()
        }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `a page flicked back to its place stays, however far it had been pulled`() = runComposeUiTest {
        open(at = 2)
        touch {
            down(center)
            go(-400f, ms = 500)
            go(100f, ms = 64)
            up()
        }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `the page goes with the finger, and back to its place`() = runComposeUiTest {
        openLoading(at = 2)
        mainClock.autoAdvance = false
        val atRest = placeholder()
        swipe(-30f, ms = 900, lift = false)
        mainClock.advanceTimeByFrame()
        val pulled = atRest - placeholder()
        assertTrue(pulled in 8..30, "it went $pulled of the finger's 30")

        touch { up() }
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(atRest, placeholder())
        assertEquals(3, reader.page)
    }

    @Test
    fun `after a turn the new page is in its place`() = runComposeUiTest {
        openLoading(at = 2)
        val atRest = placeholder()
        swipe(-200f)
        assertEquals(4, reader.page)
        waitUntil(timeoutMillis = 5_000) {
            reader.paged.currentSpread.value.pages.firstOrNull()?.metadata?.pageNumber == 4
        }
        waitForIdle()
        assertEquals(atRest, placeholder())
    }

    @Test
    fun `quick swipes one after another turn a page each`() = runComposeUiTest {
        open(at = 0)
        mainClock.autoAdvance = false
        repeat(4) {
            swipe(-200f, ms = 80, lift = false)
            touch { up() }
            mainClock.advanceTimeBy(32)
        }
        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(5, reader.page)
    }

    @Test
    fun `read from right to left it goes the other way`() = runComposeUiTest {
        reader.paged.readingDirection.value = PagedReadingDirection.RIGHT_TO_LEFT
        open(at = 2)
        swipe(200f)
        assertEquals(4, reader.page)
    }

    @Test
    fun `a direction changed while reading counts at once`() = runComposeUiTest {
        open(at = 2)
        swipe(-200f)
        assertEquals(4, reader.page)
        reader.paged.onReadingDirectionChange(PagedReadingDirection.RIGHT_TO_LEFT)
        waitForIdle()
        swipe(-200f)
        assertEquals(3, reader.page)
    }

    @Test
    fun `from the last page to the end of the book, and no further`() = runComposeUiTest {
        open(at = 7)
        swipe(-200f)
        assertTrue(reader.paged.transitionPage.value is BookEnd)
        swipe(-400f)
        assertTrue(reader.paged.transitionPage.value is BookEnd, "there is no next book")
        swipe(200f)
        assertEquals(null, reader.paged.transitionPage.value)
        assertEquals(8, reader.page)
    }

    @Test
    fun `with a second finger it is no swipe`() = runComposeUiTest {
        open(at = 2)
        touch {
            down(0, center)
            repeat(10) { moveBy(0, Offset(-20f, 0f)) }
            down(1, center + Offset(50f, 80f))
            repeat(5) { moveBy(0, Offset(-20f, 0f)) }
            up(1)
            up(0)
        }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `a swipe that Android takes, for Back, turns nothing`() = runComposeUiTest {
        open(at = 2)
        touch {
            down(center)
            go(200f, ms = 200)
            cancel()
        }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `switched off in Settings, a swipe does nothing`() = runComposeUiTest {
        reader.reader.swipeToTurnPages.value = false
        open(at = 2)
        swipe(-300f)
        assertEquals(3, reader.page)
        reader.reader.swipeToTurnPages.value = true
        waitForIdle()
        swipe(-300f)
        assertEquals(4, reader.page)
    }

    @Test
    fun `with the controls open a swipe does nothing`() = runComposeUiTest {
        open(at = 2)
        onRoot().performKeyInput { pressKey(Key.M) }
        waitForIdle()
        touch {
            down(Offset(400f, 200f))
            go(-300f)
            up()
        }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `a page zoomed in on is moved first, and turned at its edge`() = runComposeUiTest {
        openLoading(at = 2)
        reader.scale.setZoom(3f)
        waitForIdle()
        assertTrue(reader.scale.canPanHorizontally(fingerMovesLeft = true))
        swipe(-100f, ms = 400)
        assertEquals(3, reader.page)

        repeat(12) { if (reader.scale.canPanHorizontally(fingerMovesLeft = true)) swipe(-400f, ms = 400) }
        assertFalse(reader.scale.canPanHorizontally(fingerMovesLeft = true))
        assertEquals(3, reader.page)
        swipe(-100f, ms = 400)
        assertEquals(4, reader.page)
    }

    @Test
    fun `turning at the edge of a page zoomed in on doesn't move it up or down`() = runComposeUiTest {
        openLoading(at = 2)
        reader.scale.setZoom(3f)
        reader.scale.setOffset(Offset(-100_000f, 0f))
        waitForIdle()
        val place = reader.scale.transformation.value.offset
        touch {
            down(center)
            go(-30f, y = 20f, ms = 900)
            up()
        }
        waitForIdle()
        assertEquals(3, reader.page)
        assertEquals(place, reader.scale.transformation.value.offset)
    }

    @Test
    fun `where a finger scrolls, it still glides on after it is let go`() = runComposeUiTest {
        openLoading(at = 2)
        var scrolled = 0f
        reader.scale.setScrollOrientation(Orientation.Vertical, reversed = false)
        reader.scale.setScrollState(ScrollableState { delta -> delta.also { scrolled += it } })
        swipe(0f, y = -200f, ms = 100, lift = false)
        waitForIdle()
        val lifted = scrolled
        touch { up() }
        waitForIdle()
        assertTrue(scrolled > lifted + 10f, "$lifted when let go, $scrolled at the end")
    }

    @Test
    fun `beside the page is the one it turns to, and at the ends of the book their card`() = runComposeUiTest {
        openLoading(at = 2)
        suspend fun beside(forward: Boolean) = reader.paged.beside(forward)
        runBlocking {
            assertEquals(listOf(4), beside(true)?.spread?.pages?.map { it.metadata.pageNumber })
            assertEquals(listOf(2), beside(false)?.spread?.pages?.map { it.metadata.pageNumber })
        }
        reader.paged.currentSpreadIndex.value = 7
        runBlocking { assertTrue(beside(true)?.card is BookEnd) }
        reader.paged.nextPage()
        runBlocking {
            assertEquals(null, beside(false)?.card, "back from the card to the page")
            assertEquals(null, beside(true), "the next book isn't open yet")
        }
        reader.paged.previousPage()
        reader.paged.currentSpreadIndex.value = 0
        runBlocking { assertTrue(beside(false)?.card is BookStart) }
    }

    /** Opens the book with two pages side by side, at these. */
    private fun ComposeUiTest.openTwoPages(first: Int) {
        openLoading(at = first - 1)
        reader.paged.onLayoutChange(PageDisplayLayout.DOUBLE_PAGES)
        waitForIdle()
        assertEquals(listOf(first, first + 1), shown())
    }

    private fun shown() = reader.paged.pageSpreads.value[reader.paged.currentSpreadIndex.value].map { it.pageNumber }

    @Test
    fun `two pages side by side - a swipe goes on by one, so none that belong together are missed`() =
        runComposeUiTest {
            openTwoPages(3)
            swipe(-200f)
            assertEquals(listOf(4, 5), shown())
            swipe(-400f, ms = 600)
            assertEquals(listOf(5, 6), shown(), "a long swipe too")
            swipe(200f)
            assertEquals(listOf(4, 5), shown())
            swipe(-30f, ms = 1000)
            assertEquals(listOf(4, 5), shown(), "too short")
        }

    /** The owner, 23 Dec: "That would reproduce actually reading the book". */
    @Test
    fun `two pages side by side - the book opens like a printed one`() = runComposeUiTest {
        openLoading(at = 1)
        reader.paged.onLayoutChange(PageDisplayLayout.DOUBLE_PAGES)
        swipe(200f)
        assertEquals(listOf(1), shown())
        val opened = runBlocking { reader.paged.beside(forward = true)!! }
        assertEquals(opened.width / 2, opened.staying, "the cover's empty inside stays, and goes over to the left")
        swipe(-200f)
        assertEquals(listOf(2), shown(), "alone, on the right")
        swipe(-200f)
        assertEquals(listOf(2, 3), shown())
        swipe(200f)
        assertEquals(listOf(2), shown())
        swipe(200f)
        assertEquals(listOf(1), shown())
        touch { click(Offset(width * .9f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf(2), shown(), "a tap opens it the same way")
        touch { click(Offset(width * .9f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf(2, 3), shown())
    }

    @Test
    fun `two pages side by side - a tap goes on by one too, from where the swipe came to`() = runComposeUiTest {
        openTwoPages(3)
        swipe(-200f)
        touch { click(Offset(width * .9f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf(5, 6), shown())
        touch { click(Offset(width * .1f, height / 2f)) }
        waitForIdle()
        assertEquals(listOf(4, 5), shown())
    }

    @Test
    fun `two pages side by side - at the book's ends a swipe shows their cards`() = runComposeUiTest {
        openTwoPages(5)
        swipe(-200f)
        swipe(-200f)
        assertEquals(listOf(7, 8), shown())
        waitUntil(timeoutMillis = 5_000) {
            reader.paged.currentSpread.value.pages.lastOrNull()?.metadata?.pageNumber == 8
        }
        mainClock.advanceTimeBy(500)
        swipe(-200f)
        assertTrue(reader.paged.transitionPage.value is BookEnd)
        swipe(200f)
        assertEquals(null, reader.paged.transitionPage.value)
        assertEquals(listOf(7, 8), shown())
    }

    /** A swipe over a window 900 wide that has come 100 to the left, and what comes in there. */
    private fun ComposeUiTest.swiped(here: Float, beside: SwipedView, check: (PageSwipe) -> Unit) {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val pages = SwipedPages(here = { SwipedView(here) {} }, beside = { beside })
        val turns = SwipeTurns("page", reader.scale, canTurn = { true }, pages = pages)
        val swipe = PageSwipe(scope)
        swipe.begin(turns, PageSwipe.Window(width = 900f, gap = 16f, isWhole = true))
        swipe.dragTo(-100f, ReaderSwipes(turns, LayoutDirection.Ltr, onTurn = {}, onSwipeUp = null, { false }))
        check(swipe)
        scope.cancel()
    }

    @Test
    fun `on a wide screen the next page comes in from the edge at once`() = runComposeUiTest {
        swiped(here = 300f, SwipedView(300f) {}) {
            // both are drawn in the middle of the window, 450: its left side is at 450 + 516 - 150
            assertEquals(516f, it.otherX("page"))
            assertEquals(null, it.seen)
        }
        // a wider one (two pages scanned as one) doesn't stand in the window before the finger has moved
        swiped(here = 300f, SwipedView(600f) {}) { assertEquals(666f, it.otherX("page")) }
    }

    @Test
    fun `of two pages the one that stays goes over to the other side, and only the two are seen`() = runComposeUiTest {
        swiped(here = 600f, SwipedView(600f, staying = 300f) {}) {
            assertEquals(-100f, it.pageX("page"))
            assertEquals(200f, it.otherX("page"), "the page in both pictures lies on itself")
            assertEquals(600f, it.seen)
        }
        // pages 300, 300 and 200 wide
        swiped(here = 600f, SwipedView(500f, staying = 300f) {}) { assertEquals(150f, it.otherX("page")) }
    }

    private fun ComposeUiTest.isMenuOpen() =
        runCatching { onNodeWithText("Close book", substring = true).assertExists() }.isSuccess

    @Test
    fun `controls by a swipe up - it opens them and turns nothing`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        open(at = 2)
        swipe(20f, y = -250f)
        assertTrue(isMenuOpen())
        assertEquals(3, reader.page)
    }

    @Test
    fun `controls by a swipe up - also when the thumb begins sideways`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        open(at = 2)
        touch {
            down(center)
            go(-24f, y = -14f, ms = 48)
            go(-60f, y = -240f, ms = 200)
            up()
        }
        waitForIdle()
        assertTrue(isMenuOpen())
        assertEquals(3, reader.page)
    }

    @Test
    fun `controls by a swipe up - swiping sideways turns as ever, also askew`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        open(at = 2)
        swipe(-200f, y = -150f)
        assertFalse(isMenuOpen())
        assertEquals(4, reader.page)
        swipe(200f, y = 150f)
        assertEquals(3, reader.page)
    }

    @Test
    fun `controls by a double tap - one tap in the middle does nothing, at the sides it turns`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        open(at = 2)
        touch { click(center) }
        mainClock.advanceTimeBy(1000)
        assertFalse(isMenuOpen())
        touch { click(Offset(width * .9f, height / 2f)) }
        mainClock.advanceTimeBy(1000)
        waitForIdle()
        assertEquals(4, reader.page)

        touch { doubleClick(center) }
        waitForIdle()
        assertTrue(isMenuOpen())
        assertEquals(4, reader.page)
    }

    @Test
    fun `controls by a swipe up - not where the finger scrolls through the pages`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        reader.open(this, platform = PlatformType.MOBILE, type = ReaderType.CONTINUOUS)
        swipe(0f, y = -250f)
        assertFalse(isMenuOpen(), "reading on opened the controls")
        touch { doubleClick(center) }
        waitForIdle()
        assertTrue(isMenuOpen())
    }

    @Test
    fun `controls by a swipe up - a page taller than the screen is moved first`() = runComposeUiTest {
        reader.reader.controlsByDoubleTap.value = true
        openLoading(at = 2)
        reader.scale.setZoom(3f)
        waitForIdle()
        swipe(0f, y = -200f)
        assertFalse(isMenuOpen(), "moving the page opened the controls")

        reader.scale.setOffset(Offset(0f, -100_000f))
        waitForIdle()
        swipe(0f, y = -200f)
        assertTrue(isMenuOpen())
    }

    @Test
    fun `without that setting a swipe up does nothing`() = runComposeUiTest {
        open(at = 2)
        swipe(20f, y = -250f)
        assertFalse(isMenuOpen())
        assertEquals(3, reader.page)
    }
}
