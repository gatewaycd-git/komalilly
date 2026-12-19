// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** fork (19 Dec): the sign-in page's local-libraries strip keeps its text readable when the strip is narrow. */
@OptIn(ExperimentalTestApi::class)
class NoServerStripTest {

    private fun layout(
        width: Dp,
        picture: String,
        check: (text: DpRect, button: DpRect) -> Unit,
    ) = runComposeUiTest {
        setContent { Box(Modifier.width(width)) { NoServerStrip(onAddLocalLibrary = {}, onOpen = {}) } }
        val text = onNodeWithText("Read the comics", substring = true).getBoundsInRoot()
        val button = onNodeWithText("Open local libraries").getBoundsInRoot()
        // a picture to look at, in build/ (not checked)
        val folder = File("build/test-pictures").apply { mkdirs() }
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(folder, picture))
        check(text, button)
    }

    @Test
    fun aNarrowStripPutsTheButtonUnderTheText() {
        layout(340.dp, "strip-narrow.png") { text, button ->
            assertTrue(button.top >= text.bottom, "the button sits under the text, not beside it")
        }
    }

    @Test
    fun aWideStripKeepsTheButtonBesideTheText() {
        layout(600.dp, "strip-wide.png") { text, button ->
            assertTrue(button.left >= text.right, "the button sits beside the text")
            assertTrue(button.top < text.bottom, "on the same line")
        }
    }
}
