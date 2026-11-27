// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * Find details book by book, for a series already matched to a source that knows books (ComicVine).
 *
 * Collected editions are ComicVine series of their own ("Blade Runner 2019: Los Angeles", one issue). They come
 * from a search for the series' name, which the series search usually made already (answers are kept a day), so
 * matching collected books costs no more requests; their details cost two each (the edition's issue, then its
 * details), only for the books that are saved or compared.
 */
class BookFinder(private val finder: Finder) {

    /**
     * [books] matched to what [series]' source lists. [collected] null decides by the books (named "Volume 2",
     * long); true or false is the user's switch between collected editions and single issues.
     * Throws [SourceProblem].
     */
    suspend fun match(series: SourceSeries, books: List<BookClues>, collected: Boolean? = null): BookMatches {
        val editions = collectedEditions(series)
        val useCollected = collected ?: (editions.isNotEmpty() && BookMatching.looksCollected(books))
        val candidates: List<BookCandidate> =
            if (useCollected) editions else finder.issues(series).map { BookCandidate.Issue(it) }
        return BookMatches(useCollected, BookMatching.match(series.title, books, candidates), candidates)
    }

    /** Whether [series] has collected editions to offer (for the switch). Throws [SourceProblem]. */
    suspend fun hasCollectedEditions(series: SourceSeries): Boolean = collectedEditions(series).isNotEmpty()

    /** Everything the source says about [candidate], for the comparison. Throws [SourceProblem]. */
    suspend fun details(candidate: BookCandidate): IssueDetails = when (candidate) {
        is BookCandidate.Issue -> finder.issueDetails(candidate.issue)
        is BookCandidate.Collected -> {
            val issue = finder.issues(candidate.edition).firstOrNull()
                ?: throw SourceProblem.BadAnswer("no issue in the edition")
            val d = finder.issueDetails(issue)
            // the edition's own name ("Blade Runner 2019: Los Angeles") says more than its issue's ("Volume 1")
            d.copy(title = candidate.edition.title.substringAfter(':').trim().ifEmpty { d.title })
        }
    }

    private suspend fun collectedEditions(series: SourceSeries): List<BookCandidate.Collected> {
        val result = finder.searchOne(series.source, series.title)
        if (result is SourceResult.Failed) throw result.problem
        val found = (result as? SourceResult.Found)?.series.orEmpty()
        return BookMatching.collectedEditions(series, found)
    }
}
