// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlin.test.Test
import kotlin.test.assertEquals

/** A series' counts while unavailable books are hidden: the hidden ones come off the count for their read status. */
class DeletedBookCountsTest {
    private val fiveBooks = SeriesBookCounts(total = 5, read = 1, inProgress = 2, unread = 2)

    @Test
    fun anUnopenedUnavailableBookComesOffTheTotalAndTheUnread() {
        assertEquals(SeriesBookCounts(4, 1, 2, 1), fiveBooks.without(listOf(null)))
    }

    @Test
    fun eachUnavailableBookComesOffItsOwnStatus() {
        assertEquals(SeriesBookCounts(2, 0, 1, 1), fiveBooks.without(listOf(true, false, null)))
    }

    @Test
    fun countsNeverGoBelowZero() {
        assertEquals(SeriesBookCounts(0, 0, 0, 0), SeriesBookCounts(1, 0, 0, 0).without(listOf(true, true)))
    }
}
