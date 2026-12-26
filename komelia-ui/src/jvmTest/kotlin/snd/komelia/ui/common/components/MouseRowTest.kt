// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rows of cards under a mouse: arrows at the sides, and dragging. */
@OptIn(ExperimentalTestApi::class)
class MouseRowTest {
    private val opened = mutableListOf<Int>()
    private val list = LazyListState()

    /** Five cards of 100 and gaps of 10 fit, the sixth is cut off. */
    private fun ComposeUiTest.show(cards: Int = 20, direction: LayoutDirection = LayoutDirection.Ltr) = setContent {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            MouseRow(list, Modifier.width(600.dp).testTag("row")) {
                LazyRow(
                    state = list,
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(cards) { Box(Modifier.size(100.dp, 150.dp).clickable { opened += it }) { Text("card $it") } }
                }
            }
        }
    }

    private fun ComposeUiTest.mouseOver() {
        onNodeWithTag("row").performMouseInput { moveTo(Offset(300f, 20f)) }
        waitForIdle()
    }

    private fun ComposeUiTest.arrows() = listOf(BACK, ON)
        .filter { onAllNodesWithContentDescription(it).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.clickArrow(name: String) {
        onNodeWithContentDescription(name).performMouseInput { click() }
        waitForIdle()
    }

    private fun ComposeUiTest.drag(from: Float, to: Float) {
        onNodeWithTag("row").performMouseInput {
            moveTo(Offset(from, 100f))
            press()
            for (step in 1..10) moveTo(Offset(from + (to - from) * step / 10, 100f), delayMillis = 16)
            // at rest before it is let go
            advanceEventTime(500)
            moveBy(Offset(0f, 1f))
            release()
        }
        waitForIdle()
    }

    @Test
    fun `the arrows come with the mouse and only where there is more`() = runComposeUiTest {
        show()
        assertEquals(emptyList(), arrows())
        mouseOver()
        assertEquals(listOf(ON), arrows())
        clickArrow(ON)
        assertEquals(listOf(BACK, ON), arrows())
        onNodeWithTag("row").performMouseInput { exit() }
        waitForIdle()
        assertEquals(emptyList(), arrows())
    }

    @Test
    fun `a row that fits has no arrows`() = runComposeUiTest {
        show(cards = 3)
        mouseOver()
        assertEquals(emptyList(), arrows())
    }

    @Test
    fun `an arrow goes on to the card that was cut off, and back again`() = runComposeUiTest {
        show()
        mouseOver()
        clickArrow(ON)
        assertEquals(5 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        clickArrow(ON)
        assertEquals(10 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        repeat(3) { clickArrow(BACK) }
        assertEquals(0 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `one click too many at the end opens no book`() = runComposeUiTest {
        show()
        mouseOver()
        repeat(8) { clickArrow(ON) }
        assertTrue(!list.canScrollForward, "at the end")
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `the row is dragged with the mouse, and letting go opens no book`() = runComposeUiTest {
        show()
        drag(from = 400f, to = 180f)
        assertEquals(2 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
        assertEquals(emptyList(), opened)
        drag(from = 180f, to = 400f)
        assertEquals(0 to 0, list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset)
    }

    @Test
    fun `a click still opens the book`() = runComposeUiTest {
        show()
        onNodeWithTag("row").performMouseInput { click(Offset(180f, 40f)) }
        waitForIdle()
        assertEquals(listOf(1), opened)
    }

    @Test
    fun `a finger swipes and taps as ever, without arrows`() = runComposeUiTest {
        show()
        onNodeWithTag("row").performTouchInput { swipeLeft() }
        waitForIdle()
        assertTrue(list.firstVisibleItemIndex > 0, "swiped")
        assertEquals(emptyList(), arrows())
        assertEquals(emptyList(), opened)
        onNodeWithTag("row").performTouchInput { click(Offset(300f, 75f)) }
        waitForIdle()
        assertEquals(1, opened.size)
    }

    @Test
    fun `read from the right, on is to the left`() = runComposeUiTest {
        show(direction = LayoutDirection.Rtl)
        drag(from = 180f, to = 400f)
        assertEquals(2, list.firstVisibleItemIndex)
        mouseOver()
        clickArrow(ON)
        assertEquals(7, list.firstVisibleItemIndex)
    }

    @Test
    fun `a row that is not a list moves too`() = runComposeUiTest {
        val state = ScrollState(0)
        setContent {
            MouseRow(state, Modifier.width(600.dp).testTag("row")) {
                Row(Modifier.horizontalScroll(state)) { repeat(20) { Box(Modifier.size(100.dp, 120.dp)) } }
            }
        }
        drag(from = 400f, to = 200f)
        assertEquals(200, state.value)
        mouseOver()
        clickArrow(ON)
        assertEquals(680, state.value)
        clickArrow(BACK)
        assertEquals(200, state.value)
    }

    private companion object {
        const val BACK = "Scroll back"
        const val ON = "Scroll on"
    }
}
