// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** What a search found, why some sources found nothing, and other names worth trying. */
data class SearchOutcome(
    val matches: List<Match>,
    val problems: List<SourceResult.Failed>,
    /** The names that were searched for. */
    val searched: List<String>,
    /** Other searches to offer ("without the subtitle", the series' other names). */
    val suggestions: List<String>,
)

/**
 * Finding the right series, strongest clues first:
 * 1. A link pasted into the search box, or links already on the series (and ComicVine issue links in its books)
 *    name the exact entry: fetched and shown first as "Already linked". No guessing.
 * 2. Otherwise the name, cleaned up ("(2012)", "[Digital]", "Vol. 3"... out, kept as clues), is searched on every
 *    source switched on. When nothing is a good match, the main title (before a subtitle) and the series' other
 *    names are tried too, at most [MAX_SEARCHES] searches in all, so a search costs few requests.
 * 3. Everything found is scored against the clues ([MatchScorer]) and sorted, best first.
 */
class DetailsSearch(private val finder: Finder) {

    /** [only]: just these sources (a book looking for its own entry asks only those that know books). */
    suspend fun search(clues: SeriesClues, typed: String? = null, only: Set<FinderSource>? = null): SearchOutcome {
        val typedText = typed?.trim()?.ifEmpty { null }
        val typedRef = typedText?.let { SourceLinks.parse(it) }
        if (typedRef != null) return exact(listOf(typedRef))

        val linked = if (typedText == null) exact(SourceLinks.parseAll(clues.links)) else null
        val queries = queriesFor(clues, typedText)
        val searchClues = if (typedText != null) clues.copy(names = listOf(typedText) + clues.names) else clues

        val searched = mutableListOf<String>()
        val found = mutableMapOf<Pair<FinderSource, String>, SourceSeries>()
        val problems = mutableMapOf<FinderSource, SourceResult.Failed>()
        var ranked = emptyList<Match>()
        for (query in queries.take(MAX_SEARCHES)) {
            searched += query
            for (result in finder.search(query, only)) when (result) {
                is SourceResult.Found -> {
                    problems.remove(result.source)
                    result.series.forEach { found.getOrPut(it.source to it.id) { it } }
                }
                is SourceResult.Failed -> {
                    // a source that answered an earlier search isn't reported as failing
                    if (found.keys.none { it.first == result.source }) problems[result.source] = result
                }
            }
            ranked = MatchScorer.rank(searchClues, found.values.toList())
            if (ranked.firstOrNull()?.confidence == Confidence.GOOD) break
        }

        val linkedMatches = linked?.matches.orEmpty()
        val linkedKeys = linkedMatches.map { it.series.source to it.series.id }.toSet()
        return SearchOutcome(
            matches = linkedMatches + ranked.filter { (it.series.source to it.series.id) !in linkedKeys },
            problems = (problems.values + linked?.problems.orEmpty()).distinctBy { it.source },
            searched = searched,
            suggestions = queries.filter { it !in searched },
        )
    }

    /** The entries [refs] name, from the sources switched on. */
    private suspend fun exact(refs: List<SourceRef>): SearchOutcome {
        val results = coroutineScope { refs.map { ref -> async { finder.lookUp(ref) } }.awaitAll() }.filterNotNull()
        val matches = results.filterIsInstance<SourceResult.Found>().flatMap { it.series }
            .distinctBy { it.source to it.id }.map { MatchScorer.linked(it) }
        return SearchOutcome(matches, results.filterIsInstance<SourceResult.Failed>(), emptyList(), emptyList())
    }

    companion object {
        const val MAX_SEARCHES = 3

        /** What to search for, in order: what was typed (or the cleaned name), its main title, the other names. */
        fun queriesFor(clues: SeriesClues, typed: String?): List<String> {
            val first = typed ?: clues.names.firstOrNull()?.let { SeriesNames.clean(it).text }
            val others = clues.names.drop(if (typed == null) 1 else 0).map { SeriesNames.clean(it).text }
            val all = listOfNotNull(first, first?.let { SeriesNames.mainTitle(it) }) + others
            // "Volume" on its own (what's left of "Volume 01") finds nothing useful: not worth a request
            return all.filter { it.isNotBlank() && !SeriesNames.isVolumeOnly(it) }
                .distinctBy { SeriesNames.normalize(it) }
        }
    }
}
