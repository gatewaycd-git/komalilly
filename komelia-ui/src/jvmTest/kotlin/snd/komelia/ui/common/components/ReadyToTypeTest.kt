// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.platform.PlatformType
import kotlin.test.Test

/** The password of a protected book: on a computer it is typed without clicking the field first. */
@OptIn(ExperimentalTestApi::class)
class ReadyToTypeTest {
    private var enabled by mutableStateOf(true)

    private fun ComposeUiTest.show(platform: PlatformType) = setContent {
        CompositionLocalProvider(LocalPlatform provides platform) {
            PasswordTextField(
                value = "",
                onValueChange = {},
                label = { Text("Password") },
                enabled = enabled,
                modifier = Modifier.testTag("field").readyToType(enabled),
            )
        }
    }

    @Test
    fun `on a computer the cursor is in it at once, and again after a wrong password`() = runComposeUiTest {
        show(PlatformType.DESKTOP)
        onNodeWithTag("field").assertIsFocused()
        enabled = false    // the password is being tried
        waitForIdle()
        onNodeWithTag("field").assert(!isFocused())
        enabled = true
        waitForIdle()
        onNodeWithTag("field").assertIsFocused()
    }

    @Test
    fun `on a phone the keyboard does not come up by itself`() = runComposeUiTest {
        show(PlatformType.MOBILE)
        onNodeWithTag("field").assertIsNotFocused()
    }
}
