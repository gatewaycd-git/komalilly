// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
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
