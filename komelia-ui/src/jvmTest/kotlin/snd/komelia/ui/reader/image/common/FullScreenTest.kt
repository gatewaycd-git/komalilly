// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import snd.komelia.ui.platform.PlatformType

/** Full screen in the comic reader on a computer. FullScreenKeysTest: F11, Alt+Enter and Escape, the window's keys. */
@OptIn(ExperimentalTestApi::class)
class FullScreenTest {
    private val reader = ReaderInTest()
    private val isFullScreen get() = reader.window.isFullscreen.value

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.isShown(text: String) =
        runCatching { onNodeWithText(text, useUnmergedTree = true).assertExists() }.isSuccess

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.click(text: String) {
        onNodeWithText(text, useUnmergedTree = true).performClick()
        waitForIdle()
    }

    @Test
    fun `Gamer Mode - F switches full screen on and off`() = runComposeUiTest {
        reader.open(this, gamerMode = true)
        press(Key.F)
        assertTrue(isFullScreen)
        press(Key.F)
        assertFalse(isFullScreen)
        onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.F) } }
        waitForIdle()
        assertFalse(isFullScreen, "Ctrl and F is something else")
    }

    @Test
    fun `without Gamer Mode F does nothing`() = runComposeUiTest {
        reader.open(this)
        press(Key.F)
        assertFalse(isFullScreen)
    }

    @Test
    fun `Escape closes the explanation, then the controls, and then it is the window's, to leave full screen`() =
        runComposeUiTest {
            reader.open(this, at = 0)
            reader.hint.show()
            waitForIdle()
            press(Key.Escape)
            assertFalse(isShown("Start reading"))
            press(Key.M)
            assertTrue(isShown("Full screen"))
            press(Key.Escape)
            assertFalse(isShown("Full screen"))
            assertTrue(reader.unused.none { it.key == Key.Escape }, "neither pressed nor let go")

            press(Key.Escape)
            assertEquals(2, reader.unused.count { it.key == Key.Escape })
        }

    @Test
    fun `the controls have a switch for it and name the keys`() = runComposeUiTest {
        reader.open(this)
        press(Key.M)
        assertTrue(isShown("F11") && isShown("Alt") && isShown("Enter"))
        click("Full screen")
        assertTrue(isFullScreen)
        click("Full screen")
        assertFalse(isFullScreen)
    }

    @Test
    fun `Gamer Mode - the controls name F`() = runComposeUiTest {
        reader.open(this, gamerMode = true)
        press(Key.M)
        assertTrue(isShown("F"))
        assertFalse(isShown("F11"))
    }

    @Test
    fun `the explanation has a button for it, and stays while it is tried out`() = runComposeUiTest {
        reader.open(this, at = 0)
        reader.hint.show()
        waitForIdle()
        assertTrue(isShown("F11") && isShown("Alt") && isShown("Enter"))
        click("Full screen")
        assertTrue(isFullScreen)
        click("Leave full screen")
        assertFalse(isFullScreen)
        assertTrue(isShown("Start reading"))
    }

    @Test
    fun `Gamer Mode - F works while the explanation is shown`() = runComposeUiTest {
        reader.open(this, at = 0, gamerMode = true)
        reader.hint.show()
        waitForIdle()
        press(Key.F)
        assertTrue(isFullScreen)
        assertTrue(isShown("Start reading"))
    }

    @Test
    fun `on a phone or tablet the controls have no such switch`() = runComposeUiTest {
        reader.open(this, platform = PlatformType.MOBILE)
        press(Key.M)
        assertFalse(isShown("Full screen"))
    }
}
