// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A book finding its own entry in a series that is several entries. Made-up names on purpose: the rules must hold
 * for any event, saga or anthology, not one series.
 */
class OwnEntryMatchingTest {
    private fun entry(title: String, confidence: Confidence = Confidence.MAYBE) = Match(
        SourceSeries(FinderSource.COMICVINE, title.hashCode().toString(), title),
        score = 0,
        confidence = confidence,
        reasons = emptyList(),
    )

    private fun issue(number: String?, quality: Confidence?, vararg reasons: BookReason) = BookMatch(
        book = BookClues("b", number, "t", null, 20),
        candidate = number?.let { BookCandidate.Issue(SourceIssue(FinderSource.COMICVINE, "i$it", "s", it)) },
        quality = quality,
        reasons = reasons.toList(),
    )

    private val name = BookNames.forSearch("Big Event: Hero and Sidekick 2 of Three")

    @Test
    fun `the entry named exactly as the book is picked over a better ranked one`() {
        val found = listOf(entry("Big Event", Confidence.GOOD), entry("Big Event: Hero & Sidekick"))
        assertEquals("Big Event: Hero & Sidekick", OwnEntryMatching.pick(name, found)?.series?.title)
    }

    @Test
    fun `a word saying what kind of issue it is doesn't stop the name matching`() {
        val oneShot = BookNames.forSearch("Big Event: Hero and Sidekick One Shot")
        val found = listOf(entry("Big Event"), entry("Big Event: Hero & Sidekick Special"))
        assertEquals("Big Event: Hero & Sidekick Special", OwnEntryMatching.pick(oneShot, found)?.series?.title)
        assertTrue(OwnEntryMatching.namesEntry(oneShot, "Big Event: Hero and Sidekick Annual"))
        assertFalse(OwnEntryMatching.namesEntry(oneShot, "Big Event: Hero and Sidekick Returns"))
        // a word that only ends in the same letters isn't a kind word
        assertFalse(OwnEntryMatching.namesEntry(BookNames.forSearch("Big Chaos"), "Big Cha"))
    }

    @Test
    fun `an event's books look like several entries, a plain series or collected volumes don't`() {
        val event = listOf(
            "Big Event 1 of Four", "Big Event: Hero and Sidekick One Shot", "Big Event 2 of Four",
            "Big Event: Rival and Friend 1 of Two", "Big Event: Rival and Friend 2 of Two",
        )
        assertTrue(OwnEntryMatching.looksLikeSeveralEntries(event))
        assertFalse(OwnEntryMatching.looksLikeSeveralEntries(listOf("Hero #1", "Hero #2", "Hero #3")))
        assertFalse(
            OwnEntryMatching.looksLikeSeveralEntries(
                listOf("Hero: Volume 1: Beginnings", "Hero: Volume 2: Endings", "Hero: Volume 3: Again"),
            ),
        )
        assertFalse(OwnEntryMatching.looksLikeSeveralEntries(listOf("Hero One Shot")))
    }

    @Test
    fun `without an exactly named entry the best ranked is used, and isn't sure`() {
        val found = listOf(entry("Big Event"), entry("Hero"))
        val picked = OwnEntryMatching.pick(name, found)
        assertEquals("Big Event", picked?.series?.title)
        assertFalse(OwnEntryMatching.entryIsSure(name, picked))
    }

    @Test
    fun `an exactly named entry, or one picked by hand, is sure`() {
        assertTrue(OwnEntryMatching.entryIsSure(name, entry("BIG EVENT: Hero and Sidekick")))
        assertTrue(OwnEntryMatching.entryIsSure(name, null))
        assertTrue(OwnEntryMatching.entryIsSure(name, entry("Something else", Confidence.GOOD)))
    }

    @Test
    fun `a sure entry and the same issue number is good`() {
        val q = OwnEntryMatching.quality(true, issue("2", Confidence.MAYBE, BookReason.SAME_NUMBER))
        assertEquals(Confidence.GOOD, q)
    }

    @Test
    fun `an unsure entry stays maybe, and nothing found stays unmatched`() {
        val unsure = OwnEntryMatching.quality(false, issue("2", Confidence.GOOD, BookReason.SAME_NUMBER))
        assertEquals(Confidence.MAYBE, unsure)
        assertEquals(null, OwnEntryMatching.quality(true, issue(null, null)))
    }
}
