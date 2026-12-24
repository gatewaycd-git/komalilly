// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlin.test.Test

/** Naming a library or a server, on a screen too low to show the name and the buttons together (a phone sideways). */
@OptIn(ExperimentalTestApi::class)
class NameColourPickerTest {
    private fun state(startOnOwnName: Boolean) =
        NameColourState(Flowers.all.first(), "My comics", null, startOnOwnName, emptyList())

    @Test
    fun `naming it yourself shows the field, ready to type in`() = runDesktopComposeUiTest(700, 200) {
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NameColourPicker(state(startOnOwnName = false))
            }
        }
        onNodeWithText("Name it yourself").performScrollTo().performClick()
        waitForIdle()
        onNode(hasSetTextAction()).assertIsDisplayed().assertIsFocused()
    }

    /** Nobody asked to type yet: no keyboard over the rest. */
    @Test
    fun `a name there already isn't typed in at once`() = runDesktopComposeUiTest(700, 600) {
        setContent { NameColourPicker(state(startOnOwnName = true)) }
        waitForIdle()
        onNode(hasSetTextAction()).assertIsNotFocused()
    }
}
