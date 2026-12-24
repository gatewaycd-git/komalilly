// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import snd.komelia.ui.common.menus.bulk.BottomOfWindow
import snd.komelia.ui.common.menus.bulk.BottomPopupBulkActionsPanel
import snd.komelia.ui.common.menus.bulk.BulkActionsContainer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bar with what can be done with the books chosen: all of it can be reached, whatever lies along the bottom. */
class ActionsForSeveralTest {
    /** Android 8 with three buttons, 1080 x 1920: 126 px of buttons at the bottom, 63 px of status bar at the top. */
    @Test
    fun `it is above Android's buttons, or the keyboard`() {
        fun top(covered: Int) = BottomOfWindow(1920, covered).calculatePosition(
            IntRect(0, 500, 1080, 900), IntSize(1080, 1920 - 63 - 126), LayoutDirection.Ltr, IntSize(1080, 136),
        )
        assertEquals(IntOffset(0, 1920 - 126 - 136), top(126))
        assertEquals(IntOffset(0, 1920 - 800 - 136), top(800))
        assertEquals(IntOffset(0, 1920 - 136), top(0))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `in a narrow window on a computer it is inside the window`() = runDesktopComposeUiTest(400, 600) {
        setContent { BottomPopupBulkActionsPanel { Text("Mark as read") } }
        val bounds = onNodeWithText("Mark as read").fetchSemanticsNode().boundsInWindow
        assertTrue(bounds.top > 500 && bounds.bottom <= 600, "$bounds")
    }

    /** After a search the keyboard is still there: a small phone showed only the upper halves of the covers. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the keyboard goes once, when choosing begins`() = runDesktopComposeUiTest(400, 600) {
        var hidden = 0
        val keyboard = object : SoftwareKeyboardController {
            override fun show() = Unit
            override fun hide() { hidden++ }
        }
        var chosen by mutableStateOf(0)
        setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                if (chosen > 0) BulkActionsContainer({}, chosen, false, {}) {}
            }
        }
        assertEquals(0, hidden)
        chosen = 1
        waitForIdle()
        assertEquals(1, hidden)
        chosen = 2
        waitForIdle()
        assertEquals(1, hidden)
    }
}
