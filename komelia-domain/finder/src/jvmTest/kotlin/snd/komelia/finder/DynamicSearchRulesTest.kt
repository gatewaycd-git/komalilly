// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The rules from the matching deep dive of 19 December (series whose right ComicVine entry was known, in the forms
 * libraries name them). Made-up names: the rules stay general.
 */
class DynamicSearchRulesTest {
    private fun cv(id: String, title: String, year: Int?, count: Int?, publisher: String? = null) = SourceSeries(
        source = FinderSource.COMICVINE, id = id, title = title, startYear = year, count = count, publisher = publisher,
    )

    /** A source that answers each search from [answers] and notes what was asked. */
    private class Fake(val answers: Map<String, List<SourceSeries>>) : SeriesSource {
        override val source = FinderSource.COMICVINE
        val asked = mutableListOf<String>()
        override suspend fun search(query: String): List<SourceSeries> {
            asked += query
            return answers[query].orEmpty()
        }
        override suspend fun byRef(ref: SourceRef): SourceSeries? = null
        override suspend fun details(series: SourceSeries): SeriesDetails = error("not used")
    }

    private fun searchWith(fake: Fake) =
        DetailsSearch(Finder(listOf(fake), isEnabled = { true }, enabledSources = { FinderSource.entries.toSet() }))

    @Test
    fun aReprintOfTheSameNameAndYearComesAfterTheOriginal() {
        // Titan's UK reprint first in the source's list, same title and year, neither count exact
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Owl & Lantern (2013)"), bookCount = 11),
            listOf(
                cv("reprint", "Owl & Lantern", 2013, 19, "Titan Comics"),
                cv("original", "Owl & Lantern", 2013, 32, "Skyline"),
            ),
        )
        assertEquals("original", ranked.first().series.id)
        // with nothing else of that name, the reprint is still found
        val onlyReprint = listOf(cv("reprint", "Owl & Lantern", 2013, 19, "Titan Comics"))
        val alone = MatchScorer.rank(SeriesClues(listOf("Owl & Lantern")), onlyReprint)
        assertEquals("reprint", alone.single().series.id)
    }

    @Test
    fun aNameThatSaysCollectedEditionFindsTheCollectedEdition() {
        // the owner's rule (19 Dec): the single issues ranked first, the collected edition second
        val found = listOf(
            cv("issues", "Amber Keys: The Lost Door", 2011, 8, "Skyline"),
            cv("collected", "Amber Keys: The Lost Door - The Collected Edition", null, 1, "Skyline"),
        )
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Amber Keys: The Lost Door - The Collected Edition"), bookCount = 1),
            found,
        )
        assertEquals("collected", ranked.first().series.id)
        assertTrue(MatchReason.SameTitle in ranked.first().reasons)
        assertTrue(MatchReason.CollectedEdition in ranked.first().reasons)
        // other edition words do the same: "Omnibus" in the name, "Omnibus" in the entry's
        val omnibus = MatchScorer.rank(
            SeriesClues(listOf("Copper Hollow Omnibus"), bookCount = 2),
            listOf(
                cv("issues", "Copper Hollow", 2015, 24, "Skyline"),
                cv("omnibus", "Copper Hollow Omnibus", 2018, 3, "Skyline"),
            ),
        )
        assertEquals("omnibus", omnibus.first().series.id)
    }

    @Test
    fun aNameThatDoesntSaySoKeepsTheSingleIssuesFirst() {
        // nothing in the name to go by: the collected edition is only a similar title, as before
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Amber Keys: The Lost Door"), bookCount = 6),
            listOf(
                cv("collected", "Amber Keys: The Lost Door - The Collected Edition", null, 1, "Skyline"),
                cv("issues", "Amber Keys: The Lost Door", 2011, 8, "Skyline"),
            ),
        )
        assertEquals("issues", ranked.first().series.id)
        assertTrue(ranked.none { MatchReason.CollectedEdition in it.reasons })
    }

    @Test
    fun anEditionWithTheBeforeItIsCutWhole() {
        // it left "Amber Keys: The Lost Door - The" to search for
        assertEquals(
            CleanName("Amber Keys: The Lost Door", null, collected = true),
            SeriesNames.clean("Amber Keys: The Lost Door - The Collected Edition"),
        )
        val complete = SeriesNames.clean("Amber Keys The Complete Edition")
        assertEquals(CleanName("Amber Keys", null, collected = true), complete)
        // "the" inside a name stays
        assertEquals("The Amber Keys", SeriesNames.clean("The Amber Keys").text)
    }

    @Test
    fun aFolderNameWithADashForAColonIsSearchedWithTheColon() {
        assertEquals("Amber Keys: The Lost Door", SeriesNames.colonForm("Amber Keys - The Lost Door"))
        assertNull(SeriesNames.colonForm("Amber Keys: The Lost Door"))
        assertNull(SeriesNames.colonForm("Spider-Fox"))
        val queries = DetailsSearch.queriesFor(SeriesClues(listOf("Amber Keys - The Lost Door (2008)")), null)
        assertEquals("Amber Keys: The Lost Door", queries.first())
    }

    @Test
    fun theNameWithoutItsSubtitleIsNeverTheSameTitle() {
        // only "Amber Keys" was found: close, but not the series "Amber Keys - The Lost Door"
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Amber Keys - The Lost Door (2008)"), bookCount = 6),
            listOf(cv("other", "Amber Keys", 2009, 60)),
        )
        assertEquals(Confidence.MAYBE, ranked.single().confidence)
        assertFalse(MatchReason.SameTitle in ranked.single().reasons)
    }

    @Test
    fun aFourDigitNumberAtTheEndStaysInTheName() {
        assertEquals(CleanName("Robot Fox 2099", null), SeriesNames.clean("Robot Fox 2099"))
        assertEquals(CleanName("Robot Fox 2016", 2016, withoutYear = "Robot Fox"), SeriesNames.clean("Robot Fox 2016"))
        assertEquals(CleanName("Robot Fox", null), SeriesNames.clean("Robot Fox 012"))
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Robot Fox 2099"), bookCount = 40),
            listOf(cv("plain", "Robot Fox", 1990, 100), cv("future", "Robot Fox 2099", 1992, 46)),
        )
        assertEquals("future", ranked.first().series.id)
    }

    @Test
    fun ofSeveralRunsOfOneNameTheOneWithAsManyIssuesAsYourBooksComesFirst() {
        val runs = listOf(cv("old", "Lantern Moth", 1990, 120), cv("new", "Lantern Moth", 2011, 52))
        fun first(name: String) = MatchScorer.rank(SeriesClues(listOf(name), bookCount = 52), runs).first().series.id
        assertEquals("new", first("Lantern Moth"))
        // a year in the name still decides
        assertEquals("old", first("Lantern Moth (1990)"))
    }

    @Test
    fun anExactCountDoesNotLiftATranslation() {
        // a manga publisher's edition on ComicVine has as many volumes as the original: AniList's entry stays first
        val ranked = MatchScorer.rank(
            SeriesClues(listOf("Kaze no Tabibito"), bookCount = 30),
            listOf(
                cv("edition", "Kaze no Tabibito", 2005, 30, publisher = "Viz"),
                SourceSeries(
                    source = FinderSource.ANILIST, id = "original", title = "Kaze no Tabibito", startYear = 2004,
                ),
            ),
        )
        assertEquals("original", ranked.first().series.id)
    }

    @Test
    fun whenNoResultHasTheNameAndTheYearTheNameWithTheYearIsSearched() = runBlocking {
        val fake = Fake(
            mapOf(
                "Night Owl" to listOf(cv("1960", "Night Owl", 1960, 400), cv("1999", "Night Owl", 1999, 80)),
                "Night Owl 2016" to listOf(cv("2016", "Night Owl", 2016, 85), cv("1960", "Night Owl", 1960, 400)),
            ),
        )
        val outcome = searchWith(fake).search(SeriesClues(listOf("Night Owl (2016)"), bookCount = 85))
        assertEquals(listOf("Night Owl", "Night Owl 2016"), fake.asked)
        assertEquals("2016", outcome.matches.first().series.id)
    }

    @Test
    fun whenTheYearIsAlreadyFoundNothingMoreIsAsked() = runBlocking {
        val fake = Fake(
            mapOf("Night Owl" to listOf(cv("1999", "Night Owl", 1999, 80), cv("1960", "Night Owl", 1960, 400))),
        )
        searchWith(fake).search(SeriesClues(listOf("Night Owl (1999)"), bookCount = 80))
        assertEquals(listOf("Night Owl"), fake.asked)
    }
}
