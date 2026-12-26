// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Buttons and chips stay in one row, each in its place, however long their words are in a language. */
@OptIn(ExperimentalTestApi::class)
class SteadyRowTest {
    private fun ComposeUiTest.bounds(tag: String) = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.row(vararg texts: String, hasShort: Boolean) = setContent {
        SteadyRow(
            texts.mapIndexed { index, text ->
                val isLast = index == texts.lastIndex
                SteadyItem(short = if (hasShort && isLast) ({ Text("x", Modifier.testTag("short")) }) else null) {
                    ChipText(text, Modifier.testTag("$index"))
                }
            },
            gap = 5.dp,
            modifier = Modifier.width(200.dp),
        )
    }

    @Test
    fun `texts that fit are shown whole`() = runComposeUiTest {
        row("All", "New", "Split", hasShort = true)
        onNodeWithTag("2").assertIsDisplayed()
        onNodeWithTag("short").assertIsNotDisplayed()
    }

    @Test
    fun `where they do not fit the last one is shown by its icon, in the same row`() = runComposeUiTest {
        row("Everything", "On device", "Split it all by letter", hasShort = true)
        onNodeWithTag("2").assertIsNotDisplayed()
        assertEquals(bounds("0").top.value, bounds("short").top.value, 0.5f)
        assertTrue(bounds("short").right <= 200.dp)
    }

    @Test
    fun `what is still too long is cut, not put on a second line`() = runComposeUiTest {
        row("All", "A text far too long for a row this narrow", "Another one as long as that", hasShort = false)
        val heights = (0..2).map { with(bounds("$it")) { bottom - top } }.toSet()
        assertEquals(1, heights.size, "all as high as one line")
        assertEquals(bounds("0").top, bounds("2").top)
        assertTrue(bounds("2").right <= 200.dp, "within the row")
    }

    /** Four in a card this wide: where each one is. */
    private fun ComposeUiTest.fourIn(width: Int, vararg texts: String) = setContent {
        SteadyRow(
            texts.mapIndexed { index, text -> SteadyItem { ChipText(text, Modifier.testTag("$index")) } },
            gap = 5.dp,
            modifier = Modifier.width(width.dp),
            splitBelow = CARD_ROW,
        )
    }

    private fun ComposeUiTest.rows() = (0..3).map { bounds("$it").top }

    private fun ComposeUiTest.assertTwoAndTwo() {
        val tops = rows()
        assertEquals(tops[0], tops[1])
        assertEquals(tops[2], tops[3])
        assertTrue(tops[0] < tops[2])
    }

    @Test
    fun `in a narrow card four are on two rows whatever their words`() = runComposeUiTest {
        fourIn(300, "A", "B", "C", "D")
        assertTwoAndTwo()
    }

    @Test
    fun `long words change nothing about the rows`() = runComposeUiTest {
        fourIn(300, "Name and color of this library", "Look for changed files again", "Find details", "Remove")
        assertTwoAndTwo()
        assertTrue((0..3).all { bounds("$it").right <= 300.dp }, "within the card")
    }

    @Test
    fun `with room they are all in one row`() = runComposeUiTest {
        fourIn(600, "A", "B", "C", "D")
        assertEquals(1, rows().toSet().size)
    }

    @Test
    fun `a row can be centered`() = runComposeUiTest {
        setContent {
            SteadyRow(
                listOf(SteadyItem { ChipText("Open it", Modifier.testTag("0")) }),
                gap = 5.dp,
                modifier = Modifier.width(300.dp),
                alignment = Alignment.CenterHorizontally,
            )
        }
        assertEquals(bounds("0").left.value, (300.dp - bounds("0").right).value, 1f)
    }

    @Test
    fun `only the longest give way`() {
        assertEquals(50, longestThatFits(listOf(20, 30, 50), 100))
        assertEquals(40, longestThatFits(listOf(20, 90, 60), 100))
        assertEquals(0, longestThatFits(emptyList(), 100))
    }
}
