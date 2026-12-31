// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.ReaderType
import snd.komelia.settings.model.ReaderType.CONTINUOUS
import snd.komelia.settings.model.ReaderType.PAGED
import snd.komelia.settings.model.ReaderType.PANELS
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.reader.image.common.ReaderInTest
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Panels mode is switched on and off in the reader itself, on a computer and on a phone. */
@OptIn(ExperimentalTestApi::class)
class PanelsModeSwitchTest {
    private val reader = ReaderInTest()
    private val type get() = reader.reader.readerType.value

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.press(text: String) {
        onAllNodesWithText(text, useUnmergedTree = true).onLast().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.isShown(text: String) =
        onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.picture(name: String) = ImageIO.write(
        onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png",
        File("build/test-pictures").apply { mkdirs() }.resolve("panels-switch-$name.png"),
    )

    private fun ComposeUiTest.openOnComputer(type: ReaderType) {
        reader.open(this, type = type)
        onRoot().performKeyInput { pressKey(Key.M) }
        waitUntil { isShown("Panels mode") }
    }

    private fun ComposeUiTest.openOnPhone(type: ReaderType) {
        reader.open(
            this, type = type, platform = PlatformType.MOBILE, windowWidth = WindowSizeClass.COMPACT,
            width = 400.dp, height = 700.dp,
        )
        onNodeWithTag("reader").performTouchInput { click(Offset(200f, 350f)) }
        waitForIdle()
        onNodeWithContentDescription("Reading settings").performClick()
        waitUntil { isShown("Panels mode") }
    }

    private fun ComposeUiTest.switchesOnAndOff(name: String) {
        picture("$name-off")
        press("Panels mode")
        assertEquals(PANELS, type)
        picture("$name-on")
        press("Panels mode")
        assertEquals(PAGED, type)
    }

    @Test
    fun `on a computer`() = runComposeUiTest {
        openOnComputer(PAGED)
        switchesOnAndOff("computer")
    }

    @Test
    fun `on a phone`() = runComposeUiTest {
        openOnPhone(PAGED)
        switchesOnAndOff("phone")
    }

    @Test
    fun `on from scrolling, and off again by going back to it`() = runComposeUiTest {
        openOnPhone(CONTINUOUS)
        press("Panels mode")
        assertEquals(PANELS, type)
        press("Continuous")
        assertEquals(CONTINUOUS, type)
    }

    @Test
    fun `choosing Paged again leaves it on`() = runComposeUiTest {
        openOnPhone(PANELS)
        onNodeWithText("Paged", useUnmergedTree = true).performClick()
        waitForIdle()
        assertEquals(PANELS, type)
    }
}
