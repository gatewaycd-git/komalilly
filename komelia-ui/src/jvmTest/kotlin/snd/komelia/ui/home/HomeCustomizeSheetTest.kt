// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runDesktopComposeUiTest
import snd.komelia.ui.home.edit.getDefaultFilters
import kotlin.test.Test
import kotlin.test.assertTrue

/** The sheet's buttons are always in view: on a low screen, or with long words, they were below its edge. */
@OptIn(ExperimentalTestApi::class)
class HomeCustomizeSheetTest {
    private var isEditing = false

    private fun ComposeUiTest.open() = setContent {
        HomeCustomizeSheet(filters = getDefaultFilters(), onDone = {}, onEditFilters = { isEditing = true })
    }

    @Test
    fun `on a low screen the buttons are in view and work`() = runDesktopComposeUiTest(width = 400, height = 420) {
        open()
        onNodeWithText("Done").assertIsDisplayed()
        onNodeWithText("Edit or add filters…").assertIsDisplayed().performClick()
        waitForIdle()
        assertTrue(isEditing)
    }

    @Test
    fun `the last shelf can be scrolled to`() = runDesktopComposeUiTest(width = 400, height = 420) {
        open()
        val last = "Recently read books"
        onNode(hasScrollToIndexAction()).performScrollToNode(hasText(last))
        onNodeWithText(last).assertIsDisplayed()
        onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    fun `with room everything is there at once`() = runDesktopComposeUiTest(width = 500, height = 1100) {
        open()
        listOf("Continue reading", "Recently read books", "Edit or add filters…", "Done")
            .forEach { onNodeWithText(it).assertIsDisplayed() }
    }
}
