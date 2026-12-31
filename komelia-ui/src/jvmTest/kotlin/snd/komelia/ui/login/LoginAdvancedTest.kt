// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import snd.komelia.http.FrontService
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
import androidx.compose.ui.test.onAllNodesWithContentDescription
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

/** fork (27 Dec): a sign-in service's token under Advanced on the sign-in form. */
@OptIn(ExperimentalTestApi::class)
class LoginAdvancedTest {
    private val entries = mutableStateOf(emptyList<HeaderEntry>())

    private var error by mutableStateOf<String?>(null)

    private fun ComposeUiTest.form(theme: Theme, width: Int, scroll: Modifier = Modifier) = setContent {
        MaterialTheme(colorScheme = theme.colorScheme) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(scroll.width(width.dp).padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    LoginForm(
                        url = "https://komga.example.org", onUrlChange = {}, user = "ann", onUserChange = {},
                        password = "", onPasswordChange = {}, errorMessage = error, onLogin = {}, keepSignedIn = true,
                        apiKeySignIn = ApiKeySignIn(use = false, onUseChange = {}, key = "", onKeyChange = {}),
                        extraHeaders = ExtraHeaders(entries.value) { entries.value = it },
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.shown(field: String) =
        onNodeWithText(field).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** A picture to look at, in build/ (not checked). */
    private fun ComposeUiTest.picture(name: String) {
        val folder = File("build/test-pictures").apply { mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, name))
    }

    private fun ComposeUiTest.choose(service: String) {
        onNodeWithText("Sign-in service in front of the server").performClick()
        onNodeWithText(service).performClick()
    }

    @Test
    fun aKnownServiceOnlyAsksForItsTwoValues() = runComposeUiTest {
        form(Theme.DARK, 380)
        onNodeWithText("Sign-in service in front of the server").assertDoesNotExist()
        picture("token-folded.png")
        onNodeWithText("Advanced").performClick()
        picture("token-none.png")

        choose("Cloudflare Access")
        onNodeWithText("Header name").assertDoesNotExist()
        onNodeWithText("Client ID").performTextInput("CF-Access-Client-Id: 0123.access")
        onNodeWithText("Client Secret").performTextInput("a-secret")
        val typed = listOf(
            HeaderEntry("CF-Access-Client-Id", "0123.access"), HeaderEntry("CF-Access-Client-Secret", "a-secret")
        )
        assertEquals(typed, entries.value)
        assertEquals("0123.access", shown("Client ID"))
        assertEquals("•".repeat("a-secret".length), shown("Client Secret"))
        picture("token-cloudflare.png")
        onNodeWithContentDescription("Show value").performClick()
        assertEquals("a-secret", shown("Client Secret"))
    }

    @Test
    fun anotherServiceTakesNamesAndValues() = runComposeUiTest {
        form(Theme.DARK, 380)
        onNodeWithText("Advanced").performClick()
        choose("Another service")
        onNodeWithText("Header name").performTextInput("X-Token: 0123")
        assertEquals(listOf(HeaderEntry("X-Token", "0123")), entries.value)
        onNodeWithText("Add a header").performClick()
        onAllNodesWithText("Header name")[1].performTextInput("X-Other")
        assertEquals("X-Other", entries.value[1].name)
        picture("token-other.png")
        onAllNodesWithContentDescription("Remove this header")[1].performClick()
        assertEquals(listOf(HeaderEntry("X-Token", "0123")), entries.value)
    }

    @Test
    fun theOneKnownForAServerShowsByItself() = runComposeUiTest {
        form(Theme.LIGHT, 440)
        entries.value = listOf(HeaderEntry("P-Access-Token-Id", "abc"), HeaderEntry("P-Access-Token", "def"))
        waitForIdle()
        assertEquals("abc", shown("Access token ID"))
        picture("token-light.png")
        choose("None")
        assertEquals(emptyList(), entries.value)
    }

    /** On a tablet held sideways the message went off the screen, as the form had just grown above it. */
    @Test
    fun whatWentWrongIsSeenAlthoughTheFormGrows() = runComposeUiTest {
        form(Theme.DARK, 380, Modifier.height(500.dp).verticalScroll(ScrollState(0)))
        waitForIdle()
        error = "Enter the token"
        entries.value = FrontService.CLOUDFLARE.emptyHeaders()
        waitForIdle()
        onNodeWithText("Enter the token").assertIsDisplayed()
        onNodeWithText("Client Secret").assertIsDisplayed()
    }
}
