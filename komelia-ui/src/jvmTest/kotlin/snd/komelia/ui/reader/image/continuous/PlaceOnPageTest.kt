// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Continuous mode when the device is turned or the window gets another size: the pages get narrower and so shorter, or
 * the other way round, and the reader was at another spot, by up to a page or more.
 */
@OptIn(ExperimentalTestApi::class)
class PlaceOnPageTest {
    private val list = LazyListState()
    private val place = PlaceOnPage(list)
    private val width = mutableStateOf(800.dp)

    /** Pages half as high again as they are wide, which take another size bit by bit, as the reader's do. */
    private fun ComposeUiTest.showPages() = setContent {
        Box(Modifier.size(width.value, 500.dp)) {
            BoxWithConstraints {
                val high = maxWidth * 1.5f
                LazyColumn(state = list) {
                    items(8) { Box(Modifier.animateContentSize().fillMaxWidth().height(high)) }
                }
            }
        }
        LaunchedEffect(Unit) { snapshotFlow { list.layoutInfo }.collect { place.onLayout(it) } }
    }

    /** The page at the top, and how much of it is scrolled off. */
    private fun spot(): Pair<Int, Float> {
        val first = list.layoutInfo.visibleItemsInfo.first()
        return first.index to -first.offset.toFloat() / first.size
    }

    private fun ComposeUiTest.resizeTo(to: Int) {
        width.value = to.dp
        waitForIdle()
    }

    private fun assertSame(expected: Pair<Int, Float>, now: Pair<Int, Float>) =
        assertTrue(expected.first == now.first && abs(expected.second - now.second) < .01f, "$now instead of $expected")

    @Test
    fun `narrower and wider again, the same spot of the page is at the top`() = runComposeUiTest {
        showPages()
        runOnIdle { runBlocking { list.scrollToItem(2, 900) } }
        waitForIdle()
        val before = spot()

        resizeTo(500)
        assertSame(before, spot())
        resizeTo(800)
        assertSame(before, spot())
    }

    @Test
    fun `once the reader moves the old spot is let go`() = runComposeUiTest {
        showPages()
        runOnIdle { runBlocking { list.scrollToItem(2, 900) } }
        resizeTo(500)

        place.release()
        runOnIdle { runBlocking { list.scrollToItem(4, 100) } }
        waitForIdle()
        assertEquals(4, spot().first)
        val moved = spot()
        resizeTo(800)
        assertSame(moved, spot())
    }

    @Test
    fun `at the very end it stays at the end`() = runComposeUiTest {
        showPages()
        resizeTo(500)
        runOnIdle { runBlocking { list.scrollToItem(7, 10_000) } }
        place.release()
        waitForIdle()

        resizeTo(800)
        assertEquals(7, list.layoutInfo.visibleItemsInfo.last().index)
        resizeTo(300)    // ends, rather than asking for a spot that isn't there again and again
        assertEquals(7, list.layoutInfo.visibleItemsInfo.last().index)
    }
}
