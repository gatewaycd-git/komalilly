// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.panels

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import snd.komelia.image.ImageRect
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.reader.image.common.ReaderInTest
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookEnd
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookStart
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PageIndex
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PanelData
import snd.komelia.ui.reader.image.panels.PanelsReaderState.PanelsPage
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** The cards before and after a book in Panels mode: the one before it was off the screen, which stayed black. */
@OptIn(ExperimentalTestApi::class)
class PanelsCardTest {
    private val reader = ReaderInTest()
    private val panels get() = reader.panels
    private val view get() = reader.scale.transformation.value

    @AfterTest
    fun cleanup() = reader.close()

    /** The only page of a book, with four panels, at [panel]. */
    private fun ComposeUiTest.open(panel: Int, isWholePageShown: Boolean = false) {
        reader.open(this, pages = 1, at = 0, type = ReaderType.PANELS)
        val pageSize = IntSize(400, 600)
        val rects = listOf(0, 200).flatMap { y -> listOf(0, 200).map { x -> ImageRect(x, y, x + 200, y + 200) } }
        panels.pageMetadata.value = reader.pages(1)
        reader.scale.setTargetSize(Size(400f, 600f))
        panels.currentPage.value = PanelsPage(reader.pages(1).single(), null, PanelData(rects, pageSize, false))
        // to the panel from the one beside it, as when reading
        panels.currentPageIndex.value = PageIndex(0, if (panel == 0) 1 else panel - 1, false)
        if (panel == 0) panels.previousPanel() else panels.nextPanel()
        if (isWholePageShown) panels.nextPanel()
        waitForIdle()
    }

    private fun assertWholeIsShown() {
        assertEquals(Offset.Zero, view.offset)
        assertEquals(reader.scale.scaleForFullVisibility(), view.scale, .001f)
    }

    @Test
    fun `the card before the book is in view, and the way on is back to the first panel`() = runComposeUiTest {
        open(panel = 0)
        val atFirstPanel = view
        assertNotEquals(Offset.Zero, atFirstPanel.offset)

        panels.previousPanel()
        waitForIdle()
        assertIs<BookStart>(panels.transitionPage.value)
        assertWholeIsShown()

        panels.nextPanel()
        waitForIdle()
        assertNull(panels.transitionPage.value)
        assertEquals(0, panels.currentPageIndex.value.panel)
        assertEquals(atFirstPanel, view)
    }

    @Test
    fun `the card is in view also when gone to while the page still moves`() = runComposeUiTest {
        open(panel = 1)
        mainClock.autoAdvance = false
        panels.previousPanel()
        mainClock.advanceTimeBy(300)
        panels.previousPanel()
        mainClock.autoAdvance = true
        waitForIdle()
        assertIs<BookStart>(panels.transitionPage.value)
        assertWholeIsShown()
    }

    @Test
    fun `back from the card after the book the page is as it was left`() = runComposeUiTest {
        open(panel = 3, isWholePageShown = true)
        panels.nextPanel()
        waitForIdle()
        assertIs<BookEnd>(panels.transitionPage.value)
        assertWholeIsShown()

        panels.previousPanel()
        waitForIdle()
        assertNull(panels.transitionPage.value)
        assertEquals(PageIndex(0, 3, true), panels.currentPageIndex.value)
        assertWholeIsShown()
    }

    @Test
    fun `the direction changed while the card is shown leaves the card in view`() = runComposeUiTest {
        open(panel = 0)
        panels.previousPanel()
        panels.onReadingDirectionChange(PagedReadingDirection.RIGHT_TO_LEFT)
        waitForIdle()
        assertWholeIsShown()
    }
}
