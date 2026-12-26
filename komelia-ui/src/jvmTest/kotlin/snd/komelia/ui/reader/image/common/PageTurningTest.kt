// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.fake
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.Store

/** Turning pages on a computer: the arrows at the sides, the explanation that comes once, and Gamer Mode's keys. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class PageTurningTest {
    private val reader = ReaderInTest()

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.mouseTo(x: Float) =
        onNodeWithTag("reader").performMouseInput { moveTo(Offset(width * x, height / 2f)) }

    private fun ComposeUiTest.isShown(text: String) =
        runCatching { onNodeWithText(text, useUnmergedTree = true).assertExists() }.isSuccess

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    @Test
    fun `the arrow on the mouse's side says what a click does and which key does the same`() = runComposeUiTest {
        reader.open(this)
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
        reader.open(this)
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
        reader.open(this, at = 2)
        // on the arrow itself
        onNodeWithTag("reader").performMouseInput { click(Offset(width - 56f, height / 2f)) }
        waitForIdle()
        assertEquals(4, reader.page)
        assertTrue(isShown("4 / 8"), "still shown after the click")
        onNodeWithTag("reader").performMouseInput { click(Offset(56f, height / 2f)) }
        waitForIdle()
        assertEquals(3, reader.page)
    }

    @Test
    fun `read from right to left the sides are swapped`() = runComposeUiTest {
        reader.paged.readingDirection.value = PagedReadingDirection.RIGHT_TO_LEFT
        reader.open(this, at = 2)
        mouseTo(.1f)
        assertTrue(isShown("Next page"))
        onNodeWithTag("reader").performMouseInput { click(Offset(width * .1f, height / 2f)) }
        waitForIdle()
        assertEquals(4, reader.page)
        mouseTo(.9f)
        assertTrue(isShown("Previous page"))
    }

    @Test
    fun `the first page of the first book has no way back`() = runComposeUiTest {
        reader.open(this, at = 0)
        mouseTo(.1f)
        assertTrue(isShown("1 / 8"))
        assertFalse(isShown("Previous page"))
        assertFalse(isShown("Previous book"))
    }

    @Test
    fun `the books before and after are named`() = runComposeUiTest {
        reader.open(this, pages = 1, at = 0, previous = true, next = true)
        mouseTo(.1f)
        assertTrue(isShown("Previous book"))
        mouseTo(.9f)
        assertTrue(isShown("Next book"))
    }

    @Test
    fun `the last page of the last book leads to its end`() = runComposeUiTest {
        reader.open(this, at = 7)
        mouseTo(.9f)
        assertTrue(isShown("End of the book"))
    }

    @Test
    fun `a book of one page - from its end and from before it there is a way back to it`() = runComposeUiTest {
        reader.open(this, pages = 1, at = 0)
        press(Key.DirectionRight)
        assertTrue(reader.paged.transitionPage.value is PagedReaderState.TransitionPage.BookEnd)
        press(Key.DirectionLeft)
        assertEquals(null, reader.paged.transitionPage.value)
        press(Key.DirectionLeft)
        assertTrue(reader.paged.transitionPage.value is PagedReaderState.TransitionPage.BookStart)
        press(Key.DirectionRight)
        assertEquals(null, reader.paged.transitionPage.value)
    }

    @Test
    fun `a finger shows no arrows`() = runComposeUiTest {
        reader.open(this)
        onNodeWithTag("reader").performTouchInput { click(Offset(width * .9f, height / 2f)) }
        waitForIdle()
        assertEquals(4, reader.page, "the tap turned the page")
        assertFalse(isShown("Next page"))
    }

    @Test
    fun `on a phone or tablet there are none at all, also with a mouse`() = runComposeUiTest {
        reader.open(this, platform = PlatformType.MOBILE)
        mouseTo(.9f)
        assertFalse(isShown("Next page"))
    }

    @Test
    fun `Gamer Mode - A and D turn, and the arrow keys still do`() = runComposeUiTest {
        reader.open(this, at = 2, gamerMode = true)
        press(Key.D)
        assertEquals(4, reader.page)
        press(Key.A)
        assertEquals(3, reader.page)
        press(Key.DirectionRight)
        assertEquals(4, reader.page)
        mouseTo(.9f)
        assertTrue(isShown("D"))
        mouseTo(.1f)
        assertTrue(isShown("A"))
    }

    @Test
    fun `Gamer Mode - P changes the page layout, and Alt and A don't leave the book`() = runComposeUiTest {
        reader.open(this, at = 2, gamerMode = true)
        val layout = reader.paged.layout.value
        press(Key.P)
        assertTrue(reader.paged.layout.value != layout)
        val before = reader.page
        onRoot().performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.A) } }
        waitForIdle()
        assertEquals(0, reader.exits)
        assertEquals(before, reader.page)
    }

    @Test
    fun `without Gamer Mode A does nothing and D changes the page layout`() = runComposeUiTest {
        reader.open(this, at = 2)
        val layout = reader.paged.layout.value
        press(Key.A)
        assertEquals(3, reader.page)
        press(Key.D)
        assertTrue(reader.paged.layout.value != layout)
    }

    /** The user, 24 Dec: "make sure d doesn't move forward when not in Gamer mode". */
    @Test
    fun `without Gamer Mode D stays at the page being read, wherever and however often`() {
        for (at in 0..7) ReaderInTest().use { reader ->
            runComposeUiTest {
                reader.open(this, at = at)
                reader.paged.onPageChange((at + 1) % 8)
                reader.paged.onPageChange(at)
                waitUntil { reader.paged.currentSpread.value.pages.singleOrNull()?.metadata?.pageNumber == at + 1 }
                repeat(7) {
                    onRoot().performKeyInput { pressKey(Key.D) }
                    waitForIdle()
                    val shown = reader.paged.pageSpreads.value[reader.paged.currentSpreadIndex.value]
                    assertTrue(shown.any { it.pageNumber == at + 1 }, "page ${at + 1}, D ${it + 1} times: $shown")
                }
                while (reader.paged.layout.value != PageDisplayLayout.SINGLE_PAGE) {
                    onRoot().performKeyInput { pressKey(Key.D) }
                    waitForIdle()
                }
                assertEquals(at + 1, reader.page)
            }
        }
    }

    /**
     * The user, 26 Dec: D "seems to move forward" without Gamer Mode. From two pages back to one the first of the two
     * was shown until the page being read was there: 3, then 4.
     */
    @Test
    fun `without Gamer Mode D never shows another page on the way to the next layout`() = runComposeUiTest {
        reader.open(this, at = 3)
        reader.paged.onPageChange(4)
        reader.paged.onPageChange(3)
        waitUntil { reader.paged.currentSpread.value.pages.singleOrNull()?.metadata?.pageNumber == 4 }
        val shown = mutableListOf<List<Int>>()
        fun look() {
            val spread = reader.paged.currentSpread.value
            val pages = spread.pages.map { it.metadata.pageNumber }
            shown += if (spread.layout == PageDisplayLayout.SINGLE_PAGE) pages.take(1) else pages    // as it is drawn
        }
        val watching = CoroutineScope(Dispatchers.Unconfined).launch {
            launch { reader.paged.layout.collect { look() } }
            launch { reader.paged.currentSpread.collect { look() } }
        }
        repeat(6) {
            press(Key.D)
            val wanted = reader.paged.run { pageSpreads.value[currentSpreadIndex.value] }
            waitUntil("$wanted is there") { reader.paged.currentSpread.value.pages.map { it.metadata } == wanted }
        }
        watching.cancel()
        assertTrue(shown.size > 3, "$shown")
        assertTrue(shown.all { 4 in it }, "page 4 is being read; shown: $shown")
    }

    @Test
    fun `Gamer Mode switched off while a book is open - D turns no more pages`() = runComposeUiTest {
        reader.open(this, at = 2, gamerMode = true)
        press(Key.D)
        assertEquals(4, reader.page)
        reader.gamerMode.value = false
        waitForIdle()
        press(Key.D)
        assertTrue(4 in reader.paged.pageSpreads.value[reader.paged.currentSpreadIndex.value].map { it.pageNumber })
        assertTrue(reader.paged.layout.value != PageDisplayLayout.SINGLE_PAGE, "it changed the layout")
    }

    /** The user, 26 Dec, of the Windows app: cover, blank-1, 1-2, 2-3. The keys went on by both, so 2-3 never came. */
    @Test
    fun `two pages side by side - keys and clicks go on by one, there and back`() = runComposeUiTest {
        fun ReaderInTest.shown() = paged.run { pageSpreads.value[currentSpreadIndex.value] }.map { it.pageNumber }
        val there = listOf(listOf(1), listOf(2), listOf(2, 3), listOf(3, 4), listOf(4, 5), listOf(5, 6), listOf(6, 7)) +
            listOf(listOf(7, 8))
        reader.open(this, at = 0)
        reader.paged.onLayoutChange(PageDisplayLayout.DOUBLE_PAGES)
        waitForIdle()
        fun turns(turn: () -> Unit) = listOf(reader.shown()) + List(there.size - 1) { turn(); reader.shown() }
        assertEquals(there, turns { press(Key.DirectionRight) })
        assertEquals(there.reversed(), turns { press(Key.DirectionLeft) })
        val clicked = turns {
            onRoot().performMouseInput { click(Offset(width * .9f, height / 2f)) }
            waitForIdle()
        }
        assertEquals(there, clicked)
        press(Key.DirectionRight)
        assertTrue(reader.paged.transitionPage.value != null, "after the last two comes the end of the book")
        press(Key.DirectionLeft)
        assertEquals(listOf(7, 8), reader.shown())
    }

    @Test
    fun `without Gamer Mode D and A don't scroll either`() = runComposeUiTest {
        reader.open(this, at = 2, type = ReaderType.CONTINUOUS)
        val list = reader.continuous.lazyListState
        val place = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
        repeat(3) { press(Key.D) }
        repeat(3) { press(Key.A) }
        assertEquals(place, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }

    /** All three ways of reading ask it (page by page, scrolling, by panels). */
    @Test
    fun `without Gamer Mode every key is only itself`() {
        for (key in listOf(Key.A, Key.D, Key.F, Key.P, Key.Spacebar, Key.DirectionRight)) {
            val event = KeyEvent(key = key, type = KeyEventType.KeyDown)
            assertEquals(key, ReaderKeys(gamerMode = false).keyOf(event))
            assertFalse(ReaderKeys(gamerMode = false).isFullScreen(event))
        }
    }

    @Test
    fun `between two books, with no page shown, the layout and the scale can be changed`() = runComposeUiTest {
        reader.open(this, at = 2)
        assertTrue(reader.paged.currentSpread.value.pages.isEmpty())
        val (layout, scale) = reader.paged.layout.value to reader.paged.scaleType.value
        press(Key.D)
        press(Key.O)
        press(Key.C)
        assertTrue(reader.paged.layout.value != layout)
        assertTrue(reader.paged.layoutOffset.value)
        assertTrue(reader.paged.scaleType.value != scale)
    }

    @Test
    fun `the explanation goes with a key, which doesn't turn the page as well`() = runComposeUiTest {
        reader.open(this, at = 0)
        reader.hint.show()
        waitForIdle()
        assertTrue(isShown("Click on the right of the page"))
        assertTrue(isShown("Start reading"))

        press(Key.DirectionRight)
        assertFalse(isShown("Start reading"))
        assertEquals(1, reader.page)
        press(Key.DirectionRight)
        assertEquals(2, reader.page, "the next one turns")
    }

    @Test
    fun `the key that opened the book doesn't take the explanation away`() = runComposeUiTest {
        reader.open(this, at = 0)
        onRoot().performKeyInput { keyDown(Key.Enter) }
        reader.hint.show()
        waitForIdle()
        onRoot().performKeyInput { keyUp(Key.Enter) }
        waitForIdle()
        assertTrue(isShown("Start reading"))
        onNodeWithText("Start reading", useUnmergedTree = true).performClick()
        waitForIdle()
        assertFalse(isShown("Start reading"))
        assertEquals(1, reader.page)
    }

    @Test
    fun `a click anywhere takes the explanation away and doesn't turn the page`() = runComposeUiTest {
        reader.open(this, at = 0)
        reader.hint.show()
        waitForIdle()
        onNodeWithTag("reader").performMouseInput { click(Offset(width * .9f, height * .2f)) }
        waitForIdle()
        assertFalse(isShown("Start reading"))
        assertEquals(1, reader.page)
    }

    @Test
    fun `the explanation names Gamer Mode's keys`() = runComposeUiTest {
        reader.open(this, at = 0, gamerMode = true)
        reader.hint.show()
        waitForIdle()
        assertTrue(isShown("A") && isShown("D") && isShown("Space"))
        assertTrue(isShown("Gamer Mode"), "it says why it is there again")
    }

    @Test
    fun `it is explained once - not with the second book, nor after a restart`() = runBlocking {
        val store = Store(CommonSettingsRepository::class.java)
        val first = PageTurning(store.repo)
        assertTrue(first.isToBeExplained(gamerMode = false))
        assertTrue(store.repo.getPageTurnHintShown().first(), "noted")
        assertFalse(first.isToBeExplained(gamerMode = false))
        assertFalse(PageTurning(store.repo).isToBeExplained(gamerMode = false))
    }

    @Test
    fun `switching Gamer Mode on explains its keys, once too`() = runBlocking {
        val store = Store(CommonSettingsRepository::class.java)
        val first = PageTurning(store.repo)
        assertTrue(first.isToBeExplained(gamerMode = false))
        assertTrue(first.isToBeExplained(gamerMode = true))
        assertTrue(store.repo.getGamerModeHintShown().first(), "noted")
        assertFalse(first.isToBeExplained(gamerMode = true))
        assertFalse(first.isToBeExplained(gamerMode = false), "nor the usual ones when it is switched off again")
        assertFalse(PageTurning(store.repo).isToBeExplained(gamerMode = true), "nor after a restart")
    }

    @Test
    fun `it comes with the next book after Gamer Mode is switched on, also in a book's own window`() =
        runComposeUiTest {
            val store = Store(CommonSettingsRepository::class.java)
            val turning = PageTurning(store.repo)
            var hint: ReaderHint? = null
            setContent { hint = rememberReaderHint(turning) }
            waitUntil { hint?.isShown == true }
            hint?.close()
            waitForIdle()
            assertFalse(hint!!.isShown)

            runBlocking { store.repo.putGamerMode(true) }
            waitUntil { hint?.isShown == true }
            hint?.close()

            runBlocking {
                store.repo.putGamerMode(false)
                store.repo.putGamerMode(true)
            }
            waitForIdle()
            assertFalse(hint!!.isShown)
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
        assertTrue(turning.isToBeExplained(gamerMode = false))
        assertFalse(turning.isToBeExplained(gamerMode = false))
        assertTrue(turning.isToBeExplained(gamerMode = true))
        assertFalse(turning.isToBeExplained(gamerMode = true))
    }
}
