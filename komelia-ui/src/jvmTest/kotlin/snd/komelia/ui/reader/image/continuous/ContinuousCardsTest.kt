// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import snd.komelia.image.ReaderImage
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.common.ReaderInTest
import snd.komelia.ui.vm.TestData
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The cards between the books that are read one below the other, and the place a book is left on. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ContinuousCardsTest {
    private val reader = ReaderInTest(markReadProgress = true)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun cleanup() {
        reader.close()
        Dispatchers.resetMain()
    }

    private val list get() = reader.continuous
    private fun openedBook() = reader.reader.booksState.value?.currentBook?.id?.value
    private val page get() = reader.reader.readProgressPage.value

    private fun left(id: String, at: Int, completed: Boolean = false) =
        TestData.book(id, progress = at to "2026-01-02T03:04:05Z", completed = completed)

    /** The book "book" of 8 pages, on page [at], with "before" (5 pages, left on 3) and "after" (6 pages, on 4). */
    private fun ComposeUiTest.open(at: Int, height: Int = 600, width: Int = 900) {
        reader.reader.readProgressPage.value = at
        reader.open(
            this, type = ReaderType.CONTINUOUS, height = height.dp, width = width.dp,
            previous = true, previousPages = 5, previousBook = left("before", 3),
            next = true, nextPages = 6, nextBook = left("after", 4),
        )
        runBlocking { list.initialize() }
        waitForList()
    }

    private fun ComposeUiTest.scrollTo(page: Int) {
        runOnIdle { runBlocking { list.scrollToBookPage(page) } }
        waitForIdle()
    }

    private fun ComposeUiTest.scrollBy(pixels: Float) {
        runOnIdle { runBlocking { list.lazyListState.scrollBy(pixels) } }
        waitForList()
    }

    /** The list learns of the book that is open now in the background, which takes longer on a busy computer. */
    private fun ComposeUiTest.waitForList() {
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            val open = list.pageIntervals.value.indexOfFirst { it.book.id.value == openedBook() }
            !list.isAhead(open) && list.isAhead(open + 1)
        }
        waitForIdle()
    }

    /** A card's button opens the book in the background too. */
    private fun ComposeUiTest.waitForPage(book: String, number: Int) {
        waitUntil(timeoutMillis = 10_000) { list.pageOnTop() == book to number }
        waitForList()
    }

    /** Not in the list yet is an error to isDisplayed. */
    private fun ComposeUiTest.shows(text: String) =
        onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size == 1 &&
            onNodeWithText(text, useUnmergedTree = true).isDisplayed()

    private fun ComposeUiTest.scrollUntil(text: String, step: Float) {
        repeat(60) { if (!shows(text)) scrollBy(step) }
        assertTrue(shows(text), "$text isn't come to")
    }

    @Test
    fun `it opens on the page it was left on`() = runComposeUiTest {
        open(at = 6)
        assertEquals("book" to 6, list.pageOnTop())
        assertEquals(emptyList(), reader.saved.toList())
    }

    @Test
    fun `after a book comes the next one, from its cover or from where it was left`() = runComposeUiTest {
        open(at = 7)
        scrollUntil("Start from the cover", 100f)
        assertTrue(shows("Next up"))
        assertTrue(shows("after"))
        onNodeWithText("Continue from page 4").performClick()
        waitForPage("after", 4)
        assertEquals("after", openedBook())
        assertEquals("after" to 4, list.pageOnTop())
        assertEquals(4, page)
    }

    @Test
    fun `before a book comes the one before it`() = runComposeUiTest {
        open(at = 1)
        scrollUntil("Previous book", -50f)
        assertTrue(shows("Start from the cover"))
        assertTrue(shows("before"))
        assertTrue(shows("Continue from page 3"))
        onNodeWithText("Start from the cover").performClick()
        waitForPage("before", 1)
        assertEquals("before", openedBook())
        assertEquals("before" to 1, list.pageOnTop())
        assertEquals(emptyList(), reader.saved.toList(), "its place is kept until a page is turned in it")
    }

    /** Its last page showing above the card is enough for a book to be the open one; its button is still there. */
    @Test
    fun startingTheBookBeforeFromTheCoverKeepsItsPlaceUntilItsNextPage() = runComposeUiTest {
        open(at = 1)
        scrollUntil("Start from the cover", -20f)
        repeat(60) { if (openedBook() == "book") scrollBy(-20f) }
        assertEquals("before" to 5, openedBook() to page)
        assertTrue(shows("Start from the cover"))
        assertTrue(shows("Continue from page 3"))

        onNodeWithText("Start from the cover").performClick()
        waitForPage("before", 1)
        assertEquals("before" to 1, list.pageOnTop())
        assertEquals(1, page)
        assertEquals(emptyList(), reader.saved.toList(), "its place is kept until a page is turned in it")

        repeat(60) { if (page == 1) scrollBy(100f) }
        assertEquals("before" to page, reader.saved.last())
    }

    @Test
    fun `scrolled on into a book left halfway, its place is kept until its next page`() = runComposeUiTest {
        open(at = 8)
        repeat(60) { if (openedBook() == "book") scrollBy(100f) }
        assertEquals("after", openedBook())
        assertEquals(1, page)
        assertEquals(emptyList(), reader.saved.filter { it.first == "after" })

        repeat(60) { if (page == 1) scrollBy(100f) }
        assertEquals(listOf("after" to 2), reader.saved.filter { it.first == "after" })
    }

    @Test
    fun `when the next book's newer version is wanted instead, this one stays read`() = runComposeUiTest {
        open(at = 8)
        runBlocking { reader.reader.onProgressChange(8) }
        reader.reader.beforeNextBook = { false }
        repeat(20) { scrollBy(100f) }
        assertEquals("book", openedBook())
        assertEquals(listOf("book" to 8), reader.saved.toList().distinct())
    }

    @Test
    fun `books shorter than the window are scrolled past in one go`() = runComposeUiTest {
        val books = listOf("book" to 8, "after" to 1, "third" to 1, "fourth" to 6)
        reader.series += books.map { (id, pages) -> TestData.book(id) to pages }
        reader.reader.readProgressPage.value = 8
        reader.open(this, type = ReaderType.CONTINUOUS, next = true, nextPages = 1)
        runBlocking { list.initialize() }
        waitForList()
        repeat(80) { if (openedBook() != "fourth") scrollBy(200f) }
        assertEquals("fourth", openedBook())
        assertEquals(1, page)
        assertEquals(
            listOf("after" to 1, "third" to 1, "fourth" to 1), reader.saved.toList().filter { it.first != "book" },
        )

        // back over both of them at once: the pages between aren't seen
        val going = reader.scope.launch {
            list.onCurrentPageChange(list.pageIntervals.value.first().pages.last())
        }
        waitUntil(timeoutMillis = 10_000) { going.isCompleted }
        assertEquals("book", openedBook())
        assertEquals(8, page)
        assertEquals("fourth" to 1, reader.saved.last(), "nothing is saved of the books gone back over")
    }

    /** The list left one out, was at none of its books then, and nothing that waited for it went on. */
    @Test
    fun booksThatChangeFasterThanTheListAreAllGoneOver() = runComposeUiTest {
        val books = listOf("book" to 8, "after" to 1, "third" to 1)
        reader.series += books.map { (id, pages) -> TestData.book(id) to pages }
        reader.reader.readProgressPage.value = 8
        reader.open(this, type = ReaderType.CONTINUOUS, next = true, nextPages = 1)
        runBlocking { list.initialize() }
        waitForList()
        repeat(50) {
            runBlocking {
                reader.reader.loadNextBook()
                reader.reader.loadNextBook()
            }
            waitForList()
            assertEquals("third", openedBook())
            runBlocking {
                reader.reader.loadPreviousBook()
                reader.reader.loadPreviousBook()
            }
            waitForList()
            assertEquals("book", openedBook())
        }
        assertEquals(listOf("book", "after", "third"), list.pageIntervals.value.map { it.book.id.value })
    }

    @Test
    fun `Home goes to the first page, not to the card before it`() = runComposeUiTest {
        open(at = 6)
        scrollTo(1)
        assertEquals("book" to 1, list.pageOnTop())
        runOnIdle { runBlocking { list.scrollToLastPage() } }
        waitForIdle()
        assertEquals(8, page)
    }

    @Test
    fun `at both ends of the series it says so`() = runComposeUiTest {
        reader.reader.readProgressPage.value = 1
        reader.open(this, pages = 2, type = ReaderType.CONTINUOUS)
        runBlocking { list.initialize() }
        waitForList()
        scrollUntil("There’s no previous book", -100f)
        scrollUntil("There's no next book", 100f)
    }

    @Test
    fun `a book without pages has its card, and the pages after it are where they should be`() = runComposeUiTest {
        reader.reader.readProgressPage.value = 5
        reader.open(this, type = ReaderType.CONTINUOUS, previous = true)
        runBlocking { list.initialize() }
        waitForList()
        assertEquals("book" to 5, list.pageOnTop())
        scrollTo(1)
        scrollUntil("Previous book", -50f)
        assertTrue(shows("Open it"))
    }

    @Test
    fun `the card fits in windows of every size`() {
        val sizes = listOf(360 to 340, 640 to 340, 360 to 599, 360 to 640, 960 to 600, 1000 to 700)
        val cutOff = sizes.filterNot { (width, height) ->
            var fits = false
            ReaderInTest().use { small ->
                runComposeUiTest {
                    small.reader.readProgressPage.value = 1
                    small.open(
                        this, type = ReaderType.CONTINUOUS, width = width.dp, height = height.dp,
                        previous = true, previousPages = 5, previousBook = left("before", 3),
                    )
                    runBlocking { small.continuous.initialize() }
                    waitForIdle()
                    val buttons = listOf("Continue from page 3", "Start from the cover")
                    repeat(60) {
                        if (!fits) {
                            runOnIdle { runBlocking { small.continuous.lazyListState.scrollBy(-20f) } }
                            waitForIdle()
                            fits = buttons.all { text ->
                                onNodeWithText(text).isDisplayed() &&
                                    onNodeWithText(text).getUnclippedBoundsInRoot().height >= 40.dp
                            } && onNodeWithText("Previous book", useUnmergedTree = true).isDisplayed()
                        }
                    }
                }
            }
            fits
        }
        assertEquals(emptyList(), cutOff)
    }

    private fun windowEnd() = list.lazyListState.layoutInfo.viewportEndOffset

    /** The card's top and bottom in the window of the list. */
    private fun cardInView() = list.lazyListState.layoutInfo.visibleItemsInfo.single { it.key !is PageMetadata }
        .let { it.offset to it.offset + it.size }

    private fun ComposeUiTest.tap(way: Int) {
        onNodeWithTag("reader").performTouchInput { click(Offset(width * (if (way > 0) .95f else .05f), height / 2f)) }
        // no second tap comes, so it isn't a double tap
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
    }

    @Test
    fun aTapBackFromTheFirstPageShowsTheWholeCard() = runComposeUiTest {
        open(at = 1, height = 800)
        tap(-1)
        val (top, bottom) = cardInView()
        assertTrue(top >= 0 && bottom <= windowEnd(), "the card is at $top to $bottom of ${windowEnd()}")
        assertTrue(shows("Continue from page 3") && shows("Start from the cover"))
    }

    @Test
    fun aTapStopsWithACutCardWholeAndThenGoesOn() = runComposeUiTest {
        open(at = 1, height = 800)
        // the lower part of the card is above the first page
        scrollBy(-400f)
        tap(-1)
        assertEquals(0, cardInView().first)
        // the upper part of it is below the page before
        scrollBy(-400f)
        tap(1)
        assertEquals(windowEnd(), cardInView().second)
        tap(1)
        assertEquals("book", openedBook())
        assertEquals("book" to 1, list.pageOnTop())
    }

    @Test
    fun aPagesSizeIsKeptOnceItsPictureIsOpen() = runComposeUiTest {
        open(at = 1)
        val shown = list.pageIntervals.value.first { it.book.id.value == "book" }.pages[0]
        // it is on the screen before anything of it is known, its size included
        val size = MutableStateFlow<IntSize?>(null)
        val picture = fake<ReaderImage> { method, _ -> if (method.name == "getOriginalSize") size else null }
        fun kept() = list.pageIntervals.value.first { it.book.id.value == "book" }.pages[0].size
        list.onPageDisplay(shown, picture)
        waitForIdle()
        assertEquals(null, kept())

        size.value = IntSize(1000, 1500)
        waitUntil(timeoutMillis = 5_000) { kept() != null }
        assertEquals(IntSize(1000, 1500), kept())
    }

    @Test
    fun aPageIsGuessedByItsOwnSizeThenByTheNearestKnownOne() = runComposeUiTest {
        open(at = 1)
        val window = 900
        fun guessed(book: String, page: Int) = list.guessPageDisplaySize(
            list.pageIntervals.value.first { it.book.id.value == book }.pages[page - 1]
        ).let { it.width to it.height }
        fun know(book: String, page: Int, size: IntSize) = list.pageIntervals.update { books ->
            books.map { shown ->
                if (shown.book.id.value != book) shown
                else shown.copy(pages = shown.pages.map { if (it.pageNumber == page) it.copy(size = size) else it })
            }
        }
        // nothing is known yet
        assertEquals(window to 300, guessed("before", 5))
        // a page of the book beside it is
        know("book", 1, IntSize(1000, 1500))
        val full = guessed("book", 1)
        assertEquals(1.5, full.second.toDouble() / full.first, .01)
        assertEquals(full, guessed("before", 5))
        // a double page is known in the book itself, the ones next to it are not
        know("before", 5, IntSize(2000, 1500))
        assertEquals(.75, guessed("before", 5).let { it.second.toDouble() / it.first }, .01)
        know("before", 1, IntSize(1000, 1500))
        assertEquals(full, guessed("before", 1), "its own size counts, not its neighbour's")
        assertEquals(full, guessed("before", 2))
    }
}

/** The first page on screen: its book and number. */
private fun ContinuousReaderState.pageOnTop() =
    lazyListState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { it.key as? PageMetadata }
        ?.let { it.bookId.value to it.pageNumber }
