// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.core.screen.Screen
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.home.edit.FilterEditScreen
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.series.SeriesScreen
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageHistoryTest {
    private class Page(override val key: String) : Screen {
        @Composable
        override fun Content() = Unit
    }

    private val history = PageHistory()
    private val home = Page("home")
    private val library = Page("library")
    private val series = Page("series")
    private val book = Page("book")

    private fun go(vararg pages: Screen) = history.seen(pages.toList())
    private fun List<Screen>?.keys() = this?.joinToString("/") { it.key }

    /** As the main window does it: the navigator tells of the change that came from here too. */
    private fun back() = history.back()?.also(history::seen).keys()
    private fun forward() = history.forward()?.also(history::seen).keys()

    @Test
    fun `back and forward go through the places, also over the sidebar`() {
        go(home)
        go(library)
        go(library, series)
        go(library, series, book)
        assertEquals("library/series", back())
        assertEquals("library", back())
        assertEquals("home", back())
        assertNull(back())
        assertEquals("library", forward())
        assertEquals("library/series", forward())
        assertEquals("library/series/book", forward())
        assertNull(forward())
        assertEquals("library/series", back())
    }

    @Test
    fun `after the back arrow, back and forward go on from there`() {
        go(home)
        go(library)
        go(library, series)
        go(library, series, book)
        go(library)
        assertEquals("library/series", forward())
        assertEquals("library", back())
        assertEquals("home", back())
    }

    @Test
    fun `a new page after going back ends what was ahead`() {
        go(home)
        go(library)
        assertEquals("home", back())
        go(home, book)
        assertNull(forward())
        assertEquals("home", back())
    }

    @Test
    fun `the same page again isn't another place`() {
        go(home)
        go(Page("home"))
        go(library)
        assertEquals("home", back())
        assertNull(back())
    }

    @Test
    fun `a series that turns out a one-shot isn't gone back to`() {
        val id = KomgaSeriesId("1")
        go(home)
        go(home, SeriesScreen(id))
        go(home, OneshotScreen(id, BookSiblingsContext.Series))
        assertEquals("home", back())
    }

    @Test
    fun `one-shot after another series keeps that series`() {
        go(SeriesScreen(KomgaSeriesId("1")))
        go(OneshotScreen(KomgaSeriesId("2"), BookSiblingsContext.Series))
        assertEquals("1", back())
    }

    @Test
    fun `Home's editor isn't a place to go back to`() {
        go(library)
        go(home)
        go(FilterEditScreen())
        go(home)
        assertEquals("library", back())
        assertEquals("home", forward())
        assertNull(forward())
    }

    @Test
    fun `what was deleted is left out`() {
        go(home)
        go(library)
        go(library, series)
        go(library, series, book)
        go(home)
        history.forget { it.key == "series" }
        assertEquals("library", back())
        assertEquals("home", back())
        assertEquals("library", forward())
        assertEquals("home", forward())
    }

    @Test
    fun `the open page deleted, the page shown instead comes after the one before it`() {
        go(home)
        go(series)
        history.forget { it.key == "series" }
        go(library)
        assertEquals("home", back())
        assertEquals("library", forward())
    }

    @Test
    fun `it doesn't grow without end`() {
        repeat(500) { go(Page("$it")) }
        var steps = 0
        while (back() != null) steps++
        assertEquals(49, steps)
    }
}
