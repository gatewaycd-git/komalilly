// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.vm.TestData
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cards past a book's last page and before its first one. */
@OptIn(ExperimentalTestApi::class)
class BookCardsTest {
    private val reader = ReaderInTest(markReadProgress = true)

    @AfterTest
    fun cleanup() = reader.close()

    private fun ComposeUiTest.press(key: Key) {
        onRoot().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.says(text: String) = onNodeWithText(text, useUnmergedTree = true).assertExists()
    private fun ComposeUiTest.doesNotSay(text: String) =
        onNodeWithText(text, substring = true, useUnmergedTree = true).assertDoesNotExist()

    private fun openedBook() = reader.reader.booksState.value?.currentBook?.id?.value
    private val page get() = reader.reader.readProgressPage.value
    private val books get() = reader.reader.booksState.value!!

    private fun left(id: String, at: Int, completed: Boolean = false) =
        TestData.book(id, progress = at to "2026-01-02T03:04:05Z", completed = completed)

    @Test
    fun `the card before a book leads to the start of the one before it`() = runComposeUiTest {
        reader.open(this, at = 0, previous = true, previousPages = 5)
        press(Key.DirectionLeft)
        says("Previous book")
        says("before")
        says("You’re reading:")
        doesNotSay("Continue from")

        onNodeWithText("Start from the cover").performClick()
        waitUntil { openedBook() == "before" }
        assertEquals(1, page)
        assertEquals("book", books.nextBook?.id?.value, "and this one comes after it")
    }

    @Test
    fun `turning on goes to the last page of the book before and to the cover of the one after`() = runComposeUiTest {
        reader.open(
            this, pages = 1, at = 0, previous = true, previousPages = 5, previousBook = left("before", 3),
            next = true, nextPages = 6, nextBook = left("after", 4),
        )
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        waitUntil { openedBook() == "after" }
        assertEquals(1, page)
        assertEquals(emptyList(), reader.saved.toList(), "the page it was left on is kept until one is turned in it")
    }

    @Test
    fun `turning on back goes to the last page of the book before`() = runComposeUiTest {
        reader.open(this, at = 0, previous = true, previousPages = 5, previousBook = left("before", 3))
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        waitUntil { openedBook() == "before" }
        assertEquals(5, page)
        assertEquals(emptyList(), reader.saved.toList(), "it isn't read by that")
    }

    @Test
    fun `a book left halfway can be gone on with, on either side`() = runComposeUiTest {
        reader.open(
            this, pages = 1, at = 0, previous = true, previousPages = 5, previousBook = left("before", 3),
            next = true, nextPages = 6, nextBook = left("after", 4),
        )
        press(Key.DirectionLeft)
        says("Start from the cover")
        says("Continue from page 3")
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        says("Next up")
        says("Start from the cover")
        onNodeWithText("Continue from page 4").performClick()
        waitUntil { openedBook() == "after" }
        assertEquals(4, page)
    }

    @Test
    fun `a new book after this one counts as begun on its cover, a read one stays read`() = runComposeUiTest {
        reader.open(this, pages = 1, at = 0, next = true, nextPages = 6)
        press(Key.DirectionRight)
        onNodeWithText("Start from the cover").performClick()
        waitUntil { reader.saved.toList() == listOf("after" to 1) }

        reader.saved.clear()
        reader.reader.booksState.value =
            books.copy(nextBook = left("read", 6, completed = true), nextBookPages = books.currentBookPages)
        runBlocking { reader.reader.loadNextBook() }
        assertEquals("read", openedBook())
        assertEquals(emptyList(), reader.saved.toList())
    }

    @Test
    fun `where a book was left is what was read here, not what was looked up at first`() = runComposeUiTest {
        reader.open(this, pages = 8, at = 0, next = true, nextPages = 6)
        runBlocking {
            reader.reader.onProgressChange(5)
            reader.reader.loadNextBook()
            assertEquals(5, reader.reader.wayInto(books.previousBook!!).leftOffAt)
            reader.reader.loadPreviousBook()
            reader.reader.onProgressChange(8)
        }
        assertNull(reader.reader.wayInto(books.currentBook).leftOffAt, "read to its end")
    }

    @Test
    fun `before the first book there is nothing to go to`() = runComposeUiTest {
        reader.open(this, at = 0)
        press(Key.DirectionLeft)
        says("There’s no previous book")
        doesNotSay("Start from the cover")
    }

    @Test
    fun `a book that isn't read as pictures is opened by itself`() = runComposeUiTest {
        reader.open(this, at = 0, previous = true, previousBook = left("before", 3))
        press(Key.DirectionLeft)
        says("Open it")
        doesNotSay("Start from the cover")
    }

    @Test
    fun `on a low screen both cards fit with their buttons`() = runComposeUiTest {
        reader.open(
            this, pages = 1, at = 0, height = 340.dp, previous = true, previousPages = 5,
            previousBook = left("before", 3), next = true, nextPages = 6, nextBook = left("after", 4),
        )
        press(Key.DirectionLeft)
        assertTrue(bottomOf("Start from the cover") < 340.dp)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertTrue(bottomOf("Start from the cover") < 340.dp)
        assertTrue(bottomOf("Continue from page 4") < 340.dp)
    }

    /** A phone upright, split in two, a small tablet sideways, and the heights at which the card changes its shape. */
    @Test
    fun `both buttons fit in windows of every size, with long titles too`() {
        val sizes = listOf(360 to 340, 640 to 340, 360 to 500, 360 to 599, 360 to 600, 360 to 640, 960 to 600)
        val cutOff = sizes.filter { (width, height) ->
            var isCutOff = false
            runComposeUiTest {
                ReaderInTest().use { small ->
                    small.open(
                        this, at = 0, width = width.dp, height = height.dp, previous = true, previousPages = 5,
                        previousBook = left("before", 3).titled("The Before and the Long, Long Way Back to the Start"),
                        book = TestData.book("book").titled("The Book That Has a Title of Three Lines on a Phone"),
                    )
                    press(Key.DirectionLeft)
                    // one without room for it is made less high, or has no place at all: that isn't displayed
                    isCutOff = !listOf("Continue from page 3", "Start from the cover").all {
                        val bounds = onNodeWithText(it).getUnclippedBoundsInRoot()
                        onNodeWithText(it).isDisplayed() && bounds.bottom <= height.dp && bounds.height >= 40.dp
                    }
                }
            }
            isCutOff
        }
        assertEquals(emptyList(), cutOff)
    }

    private fun KomeliaBook.titled(title: String) = copy(metadata = metadata.copy(title = title))

    private fun ComposeUiTest.bottomOf(button: String) = onNodeWithText(button).getUnclippedBoundsInRoot().bottom
}
