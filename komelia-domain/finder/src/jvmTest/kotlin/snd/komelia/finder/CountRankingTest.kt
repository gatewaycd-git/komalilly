// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Two entries of the same name: the one whose issue count is the number of books you have ranks first (seen with a
 * real series whose one-issue entry was the user's book, while a five-issue one of the year before ranked first).
 * Made-up names (the rule stays general).
 */
class CountRankingTest {
    private fun entry(id: String, year: Int, count: Int) = SourceSeries(
        source = FinderSource.COMICVINE, id = id, title = "Amber Lanterns", startYear = year, count = count,
    )

    @Test
    fun theEntryWithAsManyIssuesAsYourBooksRanksFirst() {
        val found = listOf(entry("five", 2022, 5), entry("one", 2023, 1))
        val ranked = MatchScorer.rank(SeriesClues(listOf("Amber Lanterns"), bookCount = 1), found)
        assertEquals("one", ranked.first().series.id)
    }

    @Test
    fun aPartRunOfALongSeriesStillPrefersTheFullerOne() {
        val found = listOf(entry("short", 2019, 4), entry("long", 2011, 60))
        val ranked = MatchScorer.rank(SeriesClues(listOf("Amber Lanterns"), bookCount = 3), found)
        assertEquals("long", ranked.first().series.id)
    }

    @Test
    fun withoutABookCountNothingChanges() {
        val found = listOf(entry("five", 2022, 5), entry("one", 2023, 1))
        val ranked = MatchScorer.rank(SeriesClues(listOf("Amber Lanterns")), found)
        assertEquals("five", ranked.first().series.id)
    }
}
