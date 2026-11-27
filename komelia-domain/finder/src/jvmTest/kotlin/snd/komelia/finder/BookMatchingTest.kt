// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Matching books to issues: numbers written many ways, titles, years, and never one issue for two books. */
class BookMatchingTest {
    private fun issue(n: String?, title: String? = null, date: String? = "2019-08-01", id: String = "i$n") =
        BookCandidate.Issue(SourceIssue(FinderSource.COMICVINE, id, "v", number = n, title = title, coverDate = date))

    @Test
    fun `numbers written differently are the same number`() {
        assertEquals("1", BookMatching.normalNumber("001"))
        assertEquals("1", BookMatching.normalNumber("#1"))
        assertEquals("1", BookMatching.normalNumber("1.0"))
        assertEquals("1.5", BookMatching.normalNumber("1.50"))
        assertEquals("0", BookMatching.normalNumber("0"))
        assertEquals("annual 1", BookMatching.normalNumber("Annual 1"))
        assertNull(BookMatching.normalNumber("  "))
    }

    @Test
    fun `single issues match by number, a maybe without anything else agreeing`() {
        val books = listOf(BookClues("b1", "001"), BookClues("b2", "2", year = 2019))
        val m = BookMatching.match("Saga", books, listOf(issue("1"), issue("2"), issue("3")))
        assertEquals("i1", (m[0].candidate as BookCandidate.Issue).issue.id)
        // nothing to compare but the number: neither side has a title, so the number decides
        assertEquals(Confidence.GOOD, m[0].quality)
        assertEquals(listOf(BookReason.SAME_NUMBER, BookReason.SAME_YEAR), m[1].reasons)
        assertEquals(Confidence.GOOD, m[1].quality)
    }

    @Test
    fun `a book with a title and an untitled issue of the same number is only a maybe`() {
        val m = BookMatching.match("Blade Runner 2019", listOf(BookClues("b", "1", "Los Angeles", year = 2020)),
            listOf(issue("1")))
        assertEquals(Confidence.MAYBE, m.single().quality)
    }

    @Test
    fun `no issue is given to two books, and a book with nothing that fits gets none`() {
        val books = listOf(BookClues("a", "1"), BookClues("b", "1"), BookClues("c", "9"))
        val m = BookMatching.match("Saga", books, listOf(issue("1"), issue("2")))
        assertEquals(1, m.count { it.candidate != null })
        assertNull(m.single { it.book.id == "c" }.candidate)
    }

    @Test
    fun `books named Volume or long ones look like collected editions`() {
        val named = listOf(BookClues("a", "1", "Saga Volume 1"), BookClues("b", "2", "Vol. 2"))
        assertTrue(BookMatching.looksCollected(named))
        assertTrue(BookMatching.looksCollected(listOf(BookClues("a", "1", pages = 160))))
        assertFalse(BookMatching.looksCollected(listOf(BookClues("a", "1", "Saga #1", pages = 28))))
    }

    @Test
    fun `collected editions are the series' name with a subtitle, same publisher, numbered by year`() {
        val series = SourceSeries(FinderSource.COMICVINE, "1", "Blade Runner 2019", publisher = "Titan Comics")
        fun ed(id: String, name: String, year: Int, publisher: String = "Titan Comics", count: Int = 1) =
            SourceSeries(FinderSource.COMICVINE, id, name, startYear = year, publisher = publisher, count = count)
        val found = listOf(
            series,
            ed("3", "Blade Runner 2019: Home Again, Home Again", 2021),
            ed("2", "Blade Runner 2019: Los Angeles", 2019),
            ed("4", "Blade Runner 2019: Off-World", 2020),
            ed("5", "Blade Runner 2019: Los Angeles", 2020, publisher = "Panini Verlag"),
            ed("6", "Blade Runner 2029", 2021, count = 12),
        )
        val editions = BookMatching.collectedEditions(series, found)
        assertEquals(listOf("2" to "1", "4" to "2", "3" to "3"), editions.map { it.edition.id to it.number })
    }

    @Test
    fun `for collected editions the subtitle wins over the place by year`() {
        fun ed(id: String, name: String, n: String) =
            BookCandidate.Collected(SourceSeries(FinderSource.COMICVINE, id, name), n)
        val editions = listOf(
            ed("la", "Blade Runner 2019: Los Angeles", "1"),
            ed("fcbd", "Blade Runner 2019: Free Comic Book Day Issue", "2"),
            ed("ow", "Blade Runner 2019: Off-World", "3"),
        )
        val m = BookMatching.match(
            "Blade Runner 2019",
            listOf(BookClues("b2", "2", "Blade Runner 2019: Volume 2: Off World")),
            editions,
        ).single()
        assertEquals("ow", (m.candidate as BookCandidate.Collected).edition.id)
        assertEquals(Confidence.GOOD, m.quality)
    }
}
