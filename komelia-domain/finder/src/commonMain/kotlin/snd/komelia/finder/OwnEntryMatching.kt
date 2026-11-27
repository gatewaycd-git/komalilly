// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * Finding a book's own entry, for a series that is several entries (an event or saga collected as one series, an
 * anthology): each book's title names its entry ("Big Event: Hero and Sidekick 2 of Three" is issue 2 of "Big Event:
 * Hero and Sidekick"). Kept general on purpose: nothing here knows any particular series.
 */
object OwnEntryMatching {

    /**
     * Whether [entryTitle] is the book's own name without its issue number ("&" and "and" alike, case, accents). A
     * word at the end that only says what kind of issue it is ("Special", "One-Shot", "Annual") is left out of both:
     * a file says "One Shot" where the source says "Special".
     */
    fun namesEntry(name: BookSearchName, entryTitle: String): Boolean =
        SeriesNames.normalize(withoutKind(entryTitle)) == SeriesNames.normalize(withoutKind(name.text))

    // a whole word only: "Chaos" doesn't end in the kind "OS"
    private val kindWord = Regex("""(?i)\s*[-:]?\s*\b(?:special|one[\s-]?shot|annual|giant[\s-]?size|os)\s*$""")

    private fun withoutKind(title: String): String = kindWord.replace(title.trim(), "").ifBlank { title }

    /**
     * Whether a series' books look like several entries collected as one series (an event or saga): their names
     * without the issue number differ, and at least one name is shared by two or more books (a mini-series inside
     * it). Collected volumes ("Volume 1: Los Angeles", "Volume 2: Off World") each have a name of their own, and a
     * plain series ("Hero #1", "Hero #2") has one name, so neither counts.
     */
    fun looksLikeSeveralEntries(bookTitles: List<String>): Boolean {
        val names = bookTitles.map { SeriesNames.normalize(withoutKind(BookNames.forSearch(it).text)) }
        val counts = names.groupingBy { it }.eachCount()
        return counts.size >= 2 && counts.values.any { it >= 2 }
    }

    /**
     * The entry to match the book in, from a search for its name: one named exactly as the book first (a search
     * ranks by its own clues, and a book has few: no book count, often no year), then the best ranked. Null when the
     * search found nothing.
     */
    fun pick(name: BookSearchName, found: List<Match>): Match? =
        found.firstOrNull { namesEntry(name, it.series.title) } ?: found.firstOrNull()

    /** Whether the [picked] entry is sure: ranked good by the search, chosen by hand, or named exactly as the book. */
    fun entryIsSure(name: BookSearchName, picked: Match?): Boolean =
        picked == null || picked.confidence != Confidence.MAYBE || namesEntry(name, picked.series.title)

    /**
     * How sure the book's match is: Good when its entry is sure and the issue is (or its number is the one its title
     * names; a book's title rarely carries the issue's own title). Null when nothing in the entry fits.
     */
    fun quality(entrySure: Boolean, issue: BookMatch): Confidence? = when {
        issue.candidate == null -> null
        entrySure && (issue.quality == Confidence.GOOD || BookReason.SAME_NUMBER in issue.reasons) -> Confidence.GOOD
        else -> Confidence.MAYBE
    }
}
