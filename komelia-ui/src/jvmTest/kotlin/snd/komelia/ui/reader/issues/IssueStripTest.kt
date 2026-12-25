// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.foundation.focusable
import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.LocalKomgaEvents
import snd.komelia.ui.Theme
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The strip of covers under a finger, a mouse and the keys. */
@OptIn(ExperimentalTestApi::class)
class IssueStripTest {
    private val opened = mutableListOf<String>()
    private lateinit var state: IssueStripState

    private fun issues(count: Int) = (1..count).map {
        when {
            it < 4 -> TestData.book("b$it", number = it.toFloat(), progress = 10 to DATE, completed = true)
            it == 6 -> TestData.book("b$it", number = it.toFloat(), progress = 4 to DATE, downloaded = true)
            else -> TestData.book("b$it", number = it.toFloat())
        }
    }

    private fun ComposeUiTest.show(
        books: List<KomeliaBook> = issues(28),
        current: String = "b4",
        width: Dp = 411.dp,
        isRightToLeft: Boolean = false,
        fontScale: Float = 1f,
        roomFor: Dp = 700.dp,
    ) {
        setContent {
            state = rememberIssueStripState()
            CompositionLocalProvider(
                LocalKomgaEvents provides MutableSharedFlow(),
                LocalDensity provides Density(1f, fontScale),
            ) {
                MaterialTheme(colorScheme = Theme.DEFAULT.colorScheme) {
                    Box(
                        Modifier.size(width, 500.dp).testTag("reader")
                            .onPreviewKeyEvent { state.onKey(it, isRightToLeft) }.focusable()
                    ) {
                        IssueStrip(
                            content = IssueStripContent(books, KomgaBookId(current)),
                            state = state,
                            isRightToLeft = isRightToLeft,
                            onOpen = { opened += it.id.value },
                            grownCover = 112.dp,
                            roomFor = roomFor,
                            modifier = Modifier.testTag("strip"),
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.cover(number: Int) =
        onNodeWithContentDescription("#$number.0, ", substring = true)

    private fun ComposeUiTest.boundsOf(number: Int): DpRect = cover(number).getUnclippedBoundsInRoot()
    private fun DpRect.middle() = (left + right) / 2
    private fun assertNear(expected: Dp, actual: Dp, what: String) =
        assertTrue(abs((expected - actual).value) < 2f, "$what: $expected, but $actual")

    private fun ComposeUiTest.tap(at: Dp, y: Dp = 40.dp) {
        onNodeWithTag("strip").performTouchInput { click(Offset(at.value, y.value)) }
        waitForIdle()
    }

    private fun ComposeUiTest.picture(name: String) = ImageIO.write(
        onRoot().captureToImage().toAwtImage(), "png",
        File("build/test-pictures").apply { mkdirs() }.resolve("issue-strip-$name.png"),
    )

    @Test
    fun `it is small at first, with the issue that is read in the middle`() = runComposeUiTest {
        show(current = "b14")
        picture("small")
        assertNear(411.dp / 2, boundsOf(14).middle(), "the middle")
        assertNear(38.dp, boundsOf(14).width, "a cover's width")
        assertFalse(state.isGrown)
    }

    @Test
    fun `the first touch only makes it grow, around the cover under the finger`() = runComposeUiTest {
        show(current = "b14")
        val at = boundsOf(16).let { it.left + it.width * 0.25f }
        tap(at)
        picture("grown")
        assertTrue(state.isGrown)
        assertEquals(null, state.picked)
        assertEquals(emptyList(), opened)
        val grown = boundsOf(16)
        assertNear(112.dp, grown.width, "a cover's width")
        assertNear(at, grown.left + grown.width * 0.25f, "the same place of the same cover")
    }

    @Test
    fun `at the edge and at both ends the touched cover stays under the finger too`() = runComposeUiTest {
        show(current = "b1")
        for ((number, part) in listOf(1 to 0.5f, 5 to 0.9f)) {
            val at = boundsOf(number).let { it.left + it.width * part }
            tap(at)
            val grown = boundsOf(number)
            assertNear(at, grown.left + grown.width * part, "cover $number")
            state.shrink()
            waitForIdle()
            assertNear(411.dp / 2, boundsOf(1).middle(), "small again, the issue that is read is in the middle")
        }
    }

    @Test
    fun `a tap on a cover gives it the button, and the next one opens it`() = runComposeUiTest {
        show(current = "b4")
        tap(boundsOf(5).middle())
        onNodeWithText("Open #5.0", useUnmergedTree = true).assertDoesNotExist()
        tap(boundsOf(5).middle())
        picture("picked")
        assertEquals("b5", state.picked?.value)
        assertEquals(emptyList(), opened)
        // another one instead
        tap(boundsOf(6).middle())
        assertEquals("b6", state.picked?.value)
        val shown = boundsOf(6)
        assertTrue(shown.left >= 0.dp && shown.right <= 411.dp, "all of it is on screen: $shown")
        tap(shown.middle())
        assertEquals(listOf("b6"), opened)
        assertFalse(state.isGrown)
    }

    @Test
    fun `a tap on the one that is read makes it small`() = runComposeUiTest {
        show()
        tap(boundsOf(5).middle())
        tap(boundsOf(4).middle())
        assertFalse(state.isGrown)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `a swipe goes along the covers, also the one that made it grow`() = runComposeUiTest {
        show(current = "b14")
        onNodeWithTag("strip").performTouchInput { swipeAlong(300f, 60f) }
        waitForIdle()
        assertTrue(state.isGrown)
        val first = state.middle
        assertTrue(first >= 13, "on to the later ones: $first")
        onNodeWithTag("strip").performTouchInput { swipeAlong(350f, 40f) }
        waitForIdle()
        assertTrue(state.middle > first, "$first, then ${state.middle}")
        assertEquals(null, state.picked, "a swipe picks nothing")
    }

    private fun androidx.compose.ui.test.TouchInjectionScope.swipeAlong(from: Float, to: Float) {
        down(Offset(from, 40f))
        for (i in 1..20) moveTo(Offset(from + (to - from) * i / 20, 40f), 20)
        up()
    }

    @Test
    fun `a mouse drags it, and its wheel turns it`() = runComposeUiTest {
        show(current = "b14")
        val strip = onNodeWithTag("strip")
        strip.performMouseInput { moveTo(Offset(200f, 40f)); scroll(1f) }
        waitForIdle()
        assertTrue(state.isGrown, "the wheel makes it grow first")
        val before = state.middle
        strip.performMouseInput { scroll(1f) }
        waitForIdle()
        assertEquals(before + 1, state.middle, "then it is a cover a notch")
        strip.performMouseInput {
            moveTo(Offset(100f, 60f))
            press()
            for (i in 1..10) moveTo(Offset(100f + 25f * i, 60f))
            release()
        }
        waitForIdle()
        assertTrue(state.middle < before, "dragged back to the earlier ones: ${state.middle}")
        assertEquals(null, state.picked, "letting go is no click")
    }

    @Test
    fun `left alone for five seconds it is small again`() = runComposeUiTest {
        show()
        tap(boundsOf(5).middle())
        mainClock.advanceTimeBy(4_000)
        tap(boundsOf(5).middle())
        mainClock.advanceTimeBy(4_000)
        assertTrue(state.isGrown, "the last tap counts")
        mainClock.advanceTimeBy(1_500)
        waitForIdle()
        assertFalse(state.isGrown)
        assertEquals(null, state.picked)
    }

    @Test
    fun `the keys go along it and open the one in the middle`() = runComposeUiTest {
        show(current = "b14")
        onNodeWithTag("reader").requestFocus()
        fun press(key: Key) { onNodeWithTag("reader").performKeyInput { pressKey(key) }; waitForIdle() }
        press(Key.DirectionRight)
        assertEquals(13, state.middle, "small, the arrows turn the pages")
        tap(411.dp / 2)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertEquals(15, state.middle)
        press(Key.DirectionLeft)
        press(Key.Enter)
        assertEquals("b15", state.picked?.value)
        press(Key.Enter)
        assertEquals(listOf("b15"), opened)
    }

    @Test
    fun `right to left it starts on the right`() = runComposeUiTest {
        show(isRightToLeft = true)
        picture("rtl")
        assertTrue(boundsOf(5).middle() < boundsOf(4).middle() && boundsOf(4).middle() < boundsOf(3).middle())
        val at = boundsOf(6).middle()
        tap(at)
        assertNear(at, boundsOf(6).middle(), "the touched cover")
        tap(at)
        picture("rtl-picked")
        assertEquals("b6", state.picked?.value)
    }

    @Test
    fun `a long series has a slider`() = runComposeUiTest {
        show(books = issues(200), current = "b120")
        assertNear(411.dp / 2, boundsOf(120).middle(), "the middle")
        tap(411.dp / 2)
        picture("long")
        assertEquals(1, onAllNodesWithText("#120.0").fetchSemanticsNodes().size, "beside the slider")
        val slider = onNodeWithContentDescription("Go along the books")
        slider.performTouchInput { swipe(center, Offset(width + 50f, centerY)) }
        waitForIdle()
        assertEquals(199, state.middle)
        slider.performTouchInput { swipe(center, Offset(-50f, centerY)) }
        waitForIdle()
        assertEquals(0, state.middle)
    }

    @Test
    fun `with large text, and where there is little room, everything fits`() {
        for ((fontScale, roomFor) in listOf(2f to 700.dp, 1f to 200.dp, 2f to 200.dp)) runComposeUiTest {
            show(fontScale = fontScale, roomFor = roomFor)
            tap(boundsOf(5).middle())
            tap(boundsOf(5).middle())
            picture("text-$fontScale-room-${roomFor.value.toInt()}")
            val strip = onNodeWithTag("strip").getUnclippedBoundsInRoot()
            assertTrue(strip.height <= roomFor + 1.dp, "$fontScale, $roomFor: ${strip.height}")
            assertTrue(boundsOf(5).bottom <= strip.bottom, "$fontScale, $roomFor: ${boundsOf(5)} in $strip")
        }
    }

    @Test
    fun `books of a read list are told apart by their series`() = runComposeUiTest {
        val books = listOf(TestData.book("b1", "Alpha"), TestData.book("b2", "Beta"), TestData.book("b3", "Gamma"))
        show(books = books, current = "b1")
        onNodeWithContentDescription("#1.0 Beta, Not started").assertExists()
    }

    private companion object {
        const val DATE = "2026-01-02T03:04:05Z"
    }
}
