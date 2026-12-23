// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.paged

import androidx.compose.ui.unit.IntSize
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES_NO_COVER
import snd.komelia.ui.reader.image.PageMetadata
import snd.komga.client.book.KomgaBookId
import kotlin.test.Test
import kotlin.test.assertEquals

/** Two pages side by side go on by one (the owner, 23 Dec: "so that splash pages don't get missed"). */
class PagePairsTest {
    private fun book(count: Int, wide: Set<Int> = emptySet()) = (1..count).map {
        PageMetadata(KomgaBookId("book"), it, if (it in wide) IntSize(2000, 1500) else IntSize(1000, 1500))
    }

    private fun PagedOn.shown() = spreads[index].map { it.pageNumber }
    private fun PagedOn.all() = spreads.map { spread -> spread.map { it.pageNumber } }

    /** What is in view from the start of the book (or its end) swipe by swipe, until there is no more. */
    private fun swipes(
        pages: List<PageMetadata>,
        forward: Boolean = true,
        layout: PageDisplayLayout = DOUBLE_PAGES,
    ): List<List<Int>> {
        val spreads = pairPages(pages, layout, offset = false)
        return generateSequence(PagedOn(spreads, if (forward) 0 else spreads.lastIndex)) {
            onByOne(it.spreads, it.index, forward, withCover = layout == DOUBLE_PAGES)
        }.onEach { assertEquals((1..pages.size).toList(), it.all().flatten(), "every page once, in order") }
            .map { it.shown() }.toList()
    }

    @Test
    fun `every two pages that follow each other are seen together`() {
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(3, 4), listOf(4, 5), listOf(5, 6)), swipes(book(6)))
        assertEquals(
            listOf(listOf(1, 2), listOf(2, 3), listOf(3, 4), listOf(4, 5)),
            swipes(book(5), layout = DOUBLE_PAGES_NO_COVER),
        )
    }

    @Test
    fun `back the same way`() {
        assertEquals(swipes(book(7)).reversed(), swipes(book(7), forward = false))
        assertEquals(listOf(listOf(6), listOf(5, 6), listOf(4, 5), listOf(3, 4), listOf(2, 3), listOf(1)),
            swipes(book(6), forward = false), "an even number of pages ends with one alone")
    }

    @Test
    fun `a page as wide as two is alone, and nothing is shown twice for it`() {
        assertEquals(
            listOf(listOf(1), listOf(2, 3), listOf(3, 4), listOf(5), listOf(6, 7), listOf(7, 8)),
            swipes(book(8, wide = setOf(5))),
        )
        assertEquals(
            listOf(listOf(8), listOf(7, 8), listOf(6, 7), listOf(5), listOf(3, 4), listOf(2, 3), listOf(1)),
            swipes(book(8, wide = setOf(5)), forward = false),
        )
        assertEquals(listOf(listOf(1), listOf(2), listOf(3), listOf(4)), swipes(book(4, wide = setOf(2, 3))))
    }

    @Test
    fun `the pages after it follow in pairs from there, for a tap`() {
        val once = onByOne(pairPages(book(8), DOUBLE_PAGES, offset = false), 1, forward = true, withCover = true)!!
        assertEquals(listOf(listOf(1), listOf(2), listOf(3, 4), listOf(5, 6), listOf(7, 8)), once.all())
        assertEquals(2, once.index)
    }

    @Test
    fun `very short books`() {
        assertEquals(listOf(listOf(1)), swipes(book(1)))
        assertEquals(listOf(listOf(1), listOf(2)), swipes(book(2)))
        assertEquals(listOf(listOf(1, 2)), swipes(book(2), layout = DOUBLE_PAGES_NO_COVER))
        assertEquals(null, onByOne(emptyList(), 0, forward = true, withCover = true))
    }
}
