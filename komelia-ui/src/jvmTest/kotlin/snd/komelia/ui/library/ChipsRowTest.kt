// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import snd.komelia.ui.common.itemlist.uncountedLetters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Browse's row of chips and its letter strip don't move what is on the page (the user, 22 Dec). */
@OptIn(ExperimentalTestApi::class)
class ChipsRowTest {
    @Test
    fun `switching Split by letter on moves nothing, at any width`() = runComposeUiTest {
        var width by mutableStateOf(300.dp)
        var split by mutableStateOf(false)
        setContent {
            BrowseFilterChipsRow(
                countLabel = "14 books",
                sortChoices = listOf(SortChoice("Title ascending", true) {}),
                applied = emptyList(),
                onClearAll = {},
                modifier = Modifier.width(width),
                split = split,
                onSplitChange = { split = it },
            )
        }

        for (w in 280..440 step 5) {
            width = w.dp
            split = false
            waitForIdle()
            val off = splitChip().getUnclippedBoundsInRoot()
            splitChip().performClick()
            waitForIdle()
            assertTrue(split, "$w dp wide: it switches it on")
            assertEquals(off, splitChip().getUnclippedBoundsInRoot(), "$w dp wide")
        }
    }

    /** With its words, or where there is no room for them its icon alone: the one of the two that is shown. */
    private fun ComposeUiTest.splitChip(): SemanticsNodeInteraction {
        val both = onAllNodes(isToggleable())
        return both[both.fetchSemanticsNodes().indices.first { both[it].isDisplayed() }]
    }

    @Test
    fun `the strip has all its letters before they are counted, and none to jump to`() {
        val up = uncountedLetters(descending = false)
        assertEquals(27, up.size)
        assertEquals('#', up.first().first)
        assertTrue(up.all { (_, start) -> start == null })
        assertEquals(up.reversed(), uncountedLetters(descending = true))
    }
}
