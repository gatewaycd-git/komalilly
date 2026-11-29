// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import snd.komelia.finder.BookNames
import snd.komelia.finder.FindDetails
import snd.komelia.finder.Match
import snd.komelia.finder.SeriesClues
import snd.komelia.finder.SourceSeries
import snd.komelia.komga.api.model.KomeliaBook

/**
 * A book's own "Find details…" when its series has no ComicVine link: a series that is several ComicVine entries
 * (an event collected as one series, like "Swords of Sorrow - The Complete Saga"), or one not looked up yet. The
 * book's title is searched on ComicVine (the source that knows books), the entry is picked, and the book is matched
 * in it as the issue its title names ("1 of Three"; 1 for a one-shot).
 */
class FindDetailsBookSearch(
    val book: KomeliaBook,
    private val findDetails: FindDetails,
    /** The book's comparison in [SourceSeries] as issue number [String]; null where it can't be made (web app). */
    private val open: (SourceSeries, String) -> FindDetailsBooksViewModel?,
    private val scope: CoroutineScope,
) {
    private val name = BookNames.forSearch(book.metadata.title)

    val query = MutableStateFlow(name.text)
    val results = MutableStateFlow<FindDetailsSheetViewModel.Results>(FindDetailsSheetViewModel.Results.Idle)

    /** The entry picked: the book's comparison in it. */
    val chosen = MutableStateFlow<FindDetailsBooksViewModel?>(null)

    private var searchJob: Job? = null

    init {
        search()
    }

    fun search(typed: String? = null) {
        searchJob?.cancel()
        searchJob = scope.launch {
            results.value = FindDetailsSheetViewModel.Results.Searching
            val clues = SeriesClues(names = listOf(name.text), year = name.year)
            val text = typed?.trim()?.takeIf { it.isNotEmpty() && it != name.text }
            val outcome = findDetails.search.search(clues, text, only = findDetails.finder.bookSources)
            results.value = FindDetailsSheetViewModel.Results.Done(outcome)
        }
    }

    fun choose(match: Match) {
        chosen.value = open(match.series, name.number ?: "1")
    }

    /** From the book's comparison to the search results again. */
    fun back() {
        chosen.value = null
    }
}
