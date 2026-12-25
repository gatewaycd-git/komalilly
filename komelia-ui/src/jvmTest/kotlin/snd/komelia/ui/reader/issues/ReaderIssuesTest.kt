// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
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
import androidx.compose.ui.unit.width
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.reader.image.common.ReaderInTest
import snd.komelia.ui.vm.TestData
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The strip of covers among the reader's other controls. */
@OptIn(ExperimentalTestApi::class)
class ReaderIssuesTest {
    private val reader = ReaderInTest()
    private val series = (1..12).map { TestData.book(if (it == 4) "book" else "b$it", number = it.toFloat()) }

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.touch(x: Float, y: Float) {
        onNodeWithTag("reader").performTouchInput { click(Offset(x, y)) }
        waitForIdle()
    }

    private fun ComposeUiTest.cover(number: Int) =
        onNodeWithContentDescription("#$number.0, ", substring = true)

    private fun ComposeUiTest.isGrown() = cover(4).getUnclippedBoundsInRoot().width > 80.dp
    private fun ComposeUiTest.isSmall() = cover(4).getUnclippedBoundsInRoot().width < 40.dp
    private fun ComposeUiTest.isShown(number: Int) =
        onAllNodesWithContentDescription("#$number.0, ", substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.isGone() = !isShown(4)

    private fun ComposeUiTest.picture(name: String) = ImageIO.write(
        onRoot().captureToImage().toAwtImage(), "png",
        File("build/test-pictures").apply { mkdirs() }.resolve("reader-issues-$name.png"),
    )

    private fun ComposeUiTest.openWithControls() {
        reader.issues = series
        reader.open(this, book = series[3])
        assertTrue(isGone())
        press(Key.M)
        waitUntil { isShown(5) }
    }

    @Test
    fun `it comes and goes with the controls, small each time`() = runComposeUiTest {
        openWithControls()
        picture("desktop")
        assertTrue(isSmall())
        touch(200f, 40f)
        assertTrue(isGrown())
        picture("desktop-grown")
        press(Key.M)
        assertTrue(isGone())
        press(Key.M)
        waitUntil { isShown(5) }
        assertTrue(isSmall())
    }

    @Test
    fun `Escape makes it small, then closes the controls, then the book`() = runComposeUiTest {
        openWithControls()
        touch(200f, 40f)
        press(Key.Escape)
        assertTrue(isSmall())
        press(Key.Escape)
        assertTrue(isGone())
        assertEquals(0, reader.exits)
        press(Key.Escape)
        assertEquals(1, reader.exits)
    }

    @Test
    fun `a tap on the page makes it small, and the next one closes the controls`() = runComposeUiTest {
        openWithControls()
        touch(200f, 40f)
        touch(450f, 450f)
        assertTrue(isSmall())
        touch(450f, 450f)
        assertTrue(isGone())
    }

    @Test
    fun `the arrows are the strip's while it is grown, and the page's when not`() = runComposeUiTest {
        openWithControls()
        val page = reader.page
        touch(200f, 40f)
        press(Key.DirectionRight)
        assertEquals(page, reader.page)
        press(Key.Escape)
        press(Key.DirectionRight)
        assertEquals(page + 1, reader.page)
    }

    @Test
    fun `on a phone it is under the title, over the whole width`() = runComposeUiTest {
        reader.issues = series
        reader.open(
            this, book = series[3], platform = PlatformType.MOBILE, windowWidth = WindowSizeClass.COMPACT,
            width = 411.dp, height = 800.dp,
        )
        touch(205f, 400f)
        waitUntil { isShown(5) }
        picture("phone")
        val small = cover(4).getUnclippedBoundsInRoot()
        assertTrue(small.top > 40.dp, "under the title: $small")
        touch(205f, small.top.value + 20f)
        assertTrue(isGrown())
        picture("phone-grown")
    }

    @Test
    fun `a book by itself has none`() = runComposeUiTest {
        reader.issues = series.subList(3, 4)
        reader.open(this, book = series[3])
        press(Key.M)
        waitForIdle()
        assertTrue(isGone())
        assertEquals(0, onAllNodesWithText("Try again").fetchSemanticsNodes().size)
    }

    @Test
    fun `when the others can't be had it says so, and tries again`() = runComposeUiTest {
        reader.issues = null
        reader.open(this, book = series[3])
        press(Key.M)
        waitUntil { onAllNodesWithText("The other books couldn't be loaded.").fetchSemanticsNodes().isNotEmpty() }
        picture("failed")
        reader.issues = series
        onNodeWithText("Try again").performClick()
        waitUntil { isShown(5) }
        onNodeWithText("The other books couldn't be loaded.").assertDoesNotExist()
    }
}
