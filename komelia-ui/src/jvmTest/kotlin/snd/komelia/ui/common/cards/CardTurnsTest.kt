// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.ui.platform.PlatformType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cards made a few at a time when many come into view at once. */
@OptIn(ExperimentalTestApi::class)
class CardTurnsTest {
    private val made = mutableSetOf<Int>()
    private var width by mutableStateOf<Dp>(100.dp)
    private var isShown by mutableStateOf(true)
    private var platform = PlatformType.DESKTOP

    /** Cards 50 wide and some 71 high, in a window 768 high: 11 rows of them, so 22 at first. */
    private fun ComposeUiTest.show(turns: Boolean = true, cards: Int = 200) = setContent {
        CompositionLocalProvider(LocalCardTurns provides if (turns) rememberCardTurns(platform) else null) {
            if (isShown) LazyVerticalGrid(GridCells.FixedSize(50.dp), Modifier.width(width)) {
                items(cards) { number ->
                    val modifier = Modifier.testTag("card $number")
                    InTurn(modifier) {
                        SideEffect { made += number }
                        Box(modifier) { Box(Modifier.aspectRatio(COVER_SHAPE)) }
                    }
                }
            }
        }
    }

    @Test
    fun `made wide at once, the new cards come a few in each frame, the first ones first`() = runComposeUiTest {
        show()
        waitForIdle()
        val before = made.size
        mainClock.autoAdvance = false
        width = 500.dp
        val steps = mutableListOf(before)
        var frames = 0
        while (frames++ < 30) {
            mainClock.advanceTimeByFrame()
            steps += made.size
        }
        assertTrue(steps.zipWithNext { a, b -> b - a }.all { it <= 5 }, "a few in each frame: $steps")
        assertTrue(steps.last() >= 100, "and all in the end: $steps")
        assertEquals((0 until made.size).toSet(), made.toSet())
    }

    @Test
    fun `an empty card is as big as the one that comes`() = runComposeUiTest {
        mainClock.autoAdvance = false
        width = 500.dp
        show()
        mainClock.advanceTimeByFrame()
        assertTrue(LAST !in made, "still to come: $made")
        val empty = onNodeWithTag("card $LAST").getUnclippedBoundsInRoot()
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(LAST in made)
        assertEquals(empty, onNodeWithTag("card $LAST").getUnclippedBoundsInRoot())
    }

    @Test
    fun `as few as a phone shows are made at once there`() = runComposeUiTest {
        platform = PlatformType.MOBILE
        mainClock.autoAdvance = false
        show(cards = 12)
        assertEquals(12, made.size)
    }

    @Test
    fun `cards left before their turn hold up no others`() = runComposeUiTest {
        mainClock.autoAdvance = false
        width = 500.dp
        show()
        isShown = false
        mainClock.advanceTimeByFrame()
        val then = made.size
        repeat(20) { mainClock.advanceTimeByFrame() }
        assertEquals(then, made.size)
        isShown = true
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(made.size >= 100, "all are made when they are back: ${made.size}")
    }

    @Test
    fun `where nothing gives turns all are made at once`() = runComposeUiTest {
        mainClock.autoAdvance = false
        width = 500.dp
        show(turns = false)
        assertTrue(made.size >= 100, "${made.size}")
    }

    private companion object {
        const val LAST = 60
    }
}
