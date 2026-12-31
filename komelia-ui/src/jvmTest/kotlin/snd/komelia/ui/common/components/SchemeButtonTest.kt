// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val HTTP = "http://"
private const val HTTPS = "https://"

/** The button before the address: what it shows after a tap is what is signed in to. */
@OptIn(ExperimentalTestApi::class)
class SchemeButtonTest {
    /** The address after a tap on each of [taps] in turn; after each the button has to show the other one. */
    private fun addressAfter(start: String, vararg taps: String, signInForm: Boolean = true): String {
        var address by mutableStateOf(start)
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    if (signInForm) OutlinedHttpTextField(address, { address = it }, warnInsecure = true)
                    else HttpTextField(address, { address = it })
                }
            }
            for (tap in taps) {
                onNodeWithText(tap, useUnmergedTree = true).performClick()
                waitForIdle()
                val shown = if (tap == HTTP) HTTPS else HTTP
                onNodeWithText(shown, useUnmergedTree = true).assertExists()
                assertEquals(shown, address.substringBefore("://") + "://", "what is shown is what is used")
            }
        }
        return address
    }

    @Test
    fun `http to https on the sign-in form`() =
        assertEquals("https://komga.example", addressAfter("http://komga.example", HTTP))

    @Test
    fun `https to http on the sign-in form`() =
        assertEquals("http://komga.example", addressAfter("https://komga.example", HTTPS))

    @Test
    fun `there and back again`() =
        assertEquals("http://komga.example:25600/komga", addressAfter("http://komga.example:25600/komga", HTTP, HTTPS))

    @Test
    fun `before an address is filled in`() = assertEquals(HTTPS, addressAfter("", HTTP))

    @Test
    fun `http to https in Settings`() =
        assertEquals("https://komga.example", addressAfter("http://komga.example", HTTP, signInForm = false))

    @Test
    fun `https to http in Settings`() =
        assertEquals("http://komga.example", addressAfter("https://komga.example", HTTPS, signInForm = false))
}
