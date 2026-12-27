// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import snd.komelia.http.HeaderEntry
import snd.komelia.ui.Theme
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** fork (27 Dec): the extra headers under Advanced on the sign-in form. */
@OptIn(ExperimentalTestApi::class)
class LoginAdvancedTest {
    private val entries = mutableStateOf(emptyList<HeaderEntry>())

    private fun ComposeUiTest.form(theme: Theme, width: Int) = setContent {
        MaterialTheme(colorScheme = theme.colorScheme) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.width(width.dp).padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    LoginForm(
                        url = "https://komga.example.org", onUrlChange = {}, user = "ann", onUserChange = {},
                        password = "", onPasswordChange = {}, errorMessage = null, onLogin = {}, keepSignedIn = true,
                        apiKeySignIn = ApiKeySignIn(use = false, onUseChange = {}, key = "", onKeyChange = {}),
                        extraHeaders = ExtraHeaders(entries.value) { entries.value = it },
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.shownValue() =
        onNodeWithText("Value").fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** A picture to look at, in build/ (not checked). */
    private fun ComposeUiTest.picture(name: String) {
        val folder = File("build/test-pictures").apply { mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, name))
    }

    @Test
    fun foldedUntilItIsOpenedAndALinePastedFillsInBoth() = runComposeUiTest {
        form(Theme.DARK, 380)
        onNodeWithText("Header name").assertDoesNotExist()
        picture("headers-folded.png")

        onNodeWithText("Advanced").performClick()
        onNodeWithText("Header name").performTextInput("CF-Access-Client-Id: 0123.access")
        assertEquals(listOf(HeaderEntry("CF-Access-Client-Id", "0123.access")), entries.value)
        assertEquals("•".repeat("0123.access".length), shownValue())
        onNodeWithContentDescription("Show value").performClick()
        assertEquals("0123.access", shownValue())

        onNodeWithText("Add a header").performClick()
        onAllNodesWithText("Header name")[1].performTextInput("CF-Access-Client-Secret")
        assertEquals("CF-Access-Client-Secret", entries.value[1].name)
        picture("headers-open.png")
    }

    @Test
    fun theOnesKnownForAServerShowByThemselves() = runComposeUiTest {
        form(Theme.LIGHT, 440)
        entries.value = listOf(HeaderEntry("X-Token", "abc"))
        waitForIdle()
        onNodeWithText("X-Token").assertExists()
        picture("headers-light.png")
        onNodeWithContentDescription("Remove this header").performClick()
        assertEquals(emptyList(), entries.value)
    }
}
