// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A source's own order breaks ties among ITS answers: with AniList and MangaUpdates switched on, ComicVine's answers
 * come after theirs in the list, and its first answer must not lose points for that (seen 18 Dec: a "Good match"
 * with ComicVine alone was only "Maybe" with all three sources). Made-up names (the rule stays general).
 */
class SourceOrderTest {
    private fun cv(id: String, title: String, count: Int) = SourceSeries(
        source = FinderSource.COMICVINE, id = id, title = title, count = count,
    )

    private fun manga(source: FinderSource, id: String, title: String) =
        SourceSeries(source = source, id = id, title = title)

    private val comicVine = listOf(
        cv("right", "Odd Stories of Tomorrow", 8),
        cv("other", "Stories of the Odd Sea", 1),
        cv("reprint", "Classic Reprints: Odd Stories of Tomorrow", 1),
    )
    private val others = listOf(
        manga(FinderSource.ANILIST, "a1", "Kinmirai Hanashi"),
        manga(FinderSource.MANGAUPDATES, "m1", "Ashita no Monogatari"),
        manga(FinderSource.MANGAUPDATES, "m2", "Kawari Monogatari"),
        manga(FinderSource.MANGAUPDATES, "m3", "Mirai no Hon"),
        manga(FinderSource.MANGAUPDATES, "m4", "Kyou no Uta"),
    )
    private val clues = SeriesClues(listOf("Odd Stories of Tomorrow"), bookCount = 1)

    @Test
    fun answersOfOtherSourcesFirstChangeNothingForComicVine() {
        val alone = MatchScorer.rank(clues, comicVine)
        val withOthers = MatchScorer.rank(clues, others + comicVine)
        val top = withOthers.first()
        assertEquals("right", top.series.id)
        assertEquals(alone.first().score, top.score)
        assertEquals(alone.first().confidence, top.confidence)
    }
}
