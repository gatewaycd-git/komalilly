// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** Dialogs above Android's keyboard: on a phone held sideways 94 to 142 dp of the screen are left for them. */
@OptIn(ExperimentalTestApi::class)
class RoomForTypingTest {
    private var height by mutableStateOf(360.dp)
    private var keyboard by mutableStateOf(false)

    @Composable
    private fun Title() = Text("Title", Modifier.height(50.dp))

    @Composable
    private fun Fields() = Column(Modifier.verticalScroll(rememberScrollState())) {
        TextField("a name", {})
        Box(Modifier.size(500.dp))
    }

    @Composable
    private fun WithButtons() = AppDialogLayout(
        body = { Fields() }, scrollbar = { Box(Modifier) }, header = { Title() },
        controlButtons = { Text("Save", Modifier.height(50.dp)) },
        contentPadding = PaddingValues(0.dp), keyboardShows = keyboard,
    )

    @Composable
    private fun WithTabs() = HeaderMakesWay({ Title() }, { Fields() }, keyboard)

    private fun ComposeUiTest.see(title: Boolean) {
        waitForIdle()
        assertEquals(title, onNodeWithText("Title").isDisplayed(), "the title at $height, keyboard: $keyboard")
        val field = onNode(hasSetTextAction())
        field.assertIsDisplayed()
        field.assertIsFocused()
        if (keyboard) assertEquals(56f, field.fetchSemanticsNode().boundsInRoot.height, "all of the field shows")
    }

    private fun typing(left: Dp, dialog: @Composable () -> Unit) = runDesktopComposeUiTest(800, 400) {
        setContent { Box(Modifier.size(800.dp, height)) { dialog() } }
        onNode(hasSetTextAction()).requestFocus()
        see(title = true)
        height = left; keyboard = true
        see(title = false)
        height = 360.dp; keyboard = false
        see(title = true)
    }

    @Test
    fun `title and buttons make way for the field typed in, and come back`() = typing(left = 94.dp) { WithButtons() }

    @Test
    fun `title and tabs do too`() = typing(left = 94.dp) { WithTabs() }

    @Test
    fun `a list that gets shorter while typing does not make the dialog shorter`() = runDesktopComposeUiTest(800, 800) {
        var found by mutableStateOf(4)
        setContent {
            Box(Modifier.size(800.dp, height)) {
                Box(Modifier.testTag("dialog")) {
                    AppDialogLayout(
                        body = { Column { repeat(found) { Text("Found $it", Modifier.height(40.dp)) } } },
                        scrollbar = { Box(Modifier) }, header = { Title() },
                        contentPadding = PaddingValues(0.dp), keyboardShows = keyboard,
                    )
                }
            }
        }
        fun shows(expected: Dp) = onNodeWithTag("dialog").assertHeightIsEqualTo(expected)
        shows(210.dp)
        found = 1
        shows(90.dp)    // without a keyboard it is as high as what it holds
        found = 4; keyboard = true
        shows(210.dp)
        found = 0
        shows(210.dp)
        height = 200.dp    // the keyboard got higher: never more than there is room for
        shows(180.dp)
        height = 360.dp; keyboard = false
        shows(50.dp)
    }

    @Test
    fun `in a window as large as the screen the dialog keeps its place, and a tap beside it closes it`() =
        runDesktopComposeUiTest(800, 800) {
            var found by mutableStateOf(4)
            var closed = 0
            keyboard = true
            setContent {
                val dialog = Modifier.width(400.dp).testTag("dialog")
                DialogInWindow(dialog, { closed++ }, Color.White, fillsWindow = true) {
                    AppDialogLayout(
                        body = { Column { repeat(found) { Text("Found $it", Modifier.height(40.dp)) } } },
                        scrollbar = { Box(Modifier) }, header = { Title() },
                        contentPadding = PaddingValues(0.dp), keyboardShows = keyboard,
                    )
                }
            }
            val before = onNodeWithTag("dialog").getBoundsInRoot()
            assertEquals(before.top, 800.dp - before.bottom, "it is in the middle")
            assertEquals(before.left, 800.dp - before.right, "it is in the middle")
            found = 0
            waitForIdle()
            assertEquals(before, onNodeWithTag("dialog").getBoundsInRoot())
            onNodeWithText("Title").performClick()
            onNodeWithTag("dialog").performTouchInput { click(bottomCenter - Offset(0f, 5f)) }
            waitForIdle()
            assertEquals(0, closed, "a tap in the dialog")
            onRoot().performTouchInput { click(Offset(20f, 20f)) }
            waitForIdle()
            assertEquals(1, closed, "a tap beside it")
        }

    @Test
    fun `they stay where there is room, and in a low window without a keyboard`() = runDesktopComposeUiTest(800, 400) {
        setContent { Box(Modifier.size(800.dp, height)) { WithButtons() } }
        keyboard = true
        waitForIdle()
        onNodeWithText("Title").assertIsDisplayed()
        onNodeWithText("Save").assertIsDisplayed()
        keyboard = false; height = 130.dp
        waitForIdle()
        onNodeWithText("Title").assertIsDisplayed()
        onNodeWithText("Save").assertIsDisplayed()
    }
}
