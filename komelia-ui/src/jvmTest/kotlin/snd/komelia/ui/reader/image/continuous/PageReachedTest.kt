// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import snd.komelia.ui.reader.image.PageMetadata
import snd.komga.client.book.KomgaBookId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The page that counts as read up to in Continuous mode, as the pages on screen change. */
class PageReachedTest {
    private fun page(number: Int, book: String = "this") = PageMetadata(KomgaBookId(book), number, null)

    private fun opened(first: Int, last: Int) = PageReached(page(first), page(last))

    @Test
    fun `pages that were on screen only before they had their size are still to be read`() {
        // a wide tablet: three pages of the guessed size fit on screen, then only the first one of the real size
        val reached = opened(1, 3)
        assertNull(reached.scrolledTo(page(1), page(1)))

        assertEquals(page(2), reached.scrolledTo(page(1), page(2)))
        assertNull(reached.scrolledTo(page(2), page(2)))
        assertEquals(page(3), reached.scrolledTo(page(2), page(3)))
    }

    @Test
    fun `going back and on again by a little stays the same page`() {
        val reached = opened(3, 3)
        assertEquals(page(4), reached.scrolledTo(page(3), page(4)))
        assertNull(reached.scrolledTo(page(3), page(3)))
        assertEquals(page(2), reached.scrolledTo(page(2), page(3)))
    }

    @Test
    fun `a jump and another book count at once`() {
        val reached = opened(1, 1)
        assertEquals(page(9), reached.scrolledTo(page(9), page(10)))
        assertEquals(page(1, "next"), reached.scrolledTo(page(10), page(1, "next")))
    }

    @Test
    fun `going back from the next book isn't going on to this one's pages`() {
        // the last page, the card and the next book's first page are on screen
        val jump = PageReached(page(10), page(1, "next"))
        assertEquals(page(1), jump.scrolledTo(page(1), page(2)))

        val little = PageReached(page(9), page(1, "next"))
        assertNull(little.scrolledTo(page(9), page(10)))
        assertEquals(page(8), little.scrolledTo(page(8), page(9)))
        assertEquals(page(10), little.scrolledTo(page(9), page(10)))
    }

    @Test
    fun `a jump to the end counts for the page, not for the next book below it`() {
        val reached = opened(1, 2)
        assertEquals(page(10), reached.scrolledTo(page(10), page(1, "next")))
    }

    @Test
    fun `pages that changed without scrolling aren't reached`() {
        val reached = opened(5, 5)
        reached.settle(page(3), page(3))
        assertNull(reached.scrolledTo(page(3), page(3)))
        assertEquals(page(4), reached.scrolledTo(page(3), page(4)))
    }
}
