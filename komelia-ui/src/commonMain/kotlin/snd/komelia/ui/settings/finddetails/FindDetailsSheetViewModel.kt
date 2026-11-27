// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.finder.FindDetails
import snd.komelia.finder.Match
import snd.komelia.finder.SearchOutcome
import snd.komelia.finder.SeriesClues
import snd.komelia.finder.SeriesDetails
import snd.komelia.finder.SourceProblem
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.search.allOfBooks

/**
 * The Find details sheet for one series: the search, its results, and the comparison with the chosen one. Runs in
 * the sheet's [scope]: closing the sheet cancels whatever is still being asked.
 */
class FindDetailsSheetViewModel(
    private val findDetails: FindDetails,
    private val bookApi: KomgaBookApi,
    val series: KomeliaSeries,
    private val scope: CoroutineScope,
) {
    val enabled: StateFlow<Boolean> = findDetails.enabled.stateIn(scope, SharingStarted.Eagerly, false)

    /** What the search box says: the cleaned-up series name to start with. */
    private val seriesName = snd.komelia.finder.SeriesNames.clean(series.metadata.title).text
    val query = MutableStateFlow(seriesName)

    sealed interface Results {
        data object Idle : Results
        data object Searching : Results
        data class Done(val outcome: SearchOutcome) : Results
    }

    val results = MutableStateFlow<Results>(Results.Idle)

    sealed interface Compare {
        data object None : Compare
        data class Loading(val match: Match) : Compare
        data class Ready(val match: Match, val details: SeriesDetails, val fields: List<FieldChoice>) : Compare
        data class Failed(val match: Match, val problem: SourceProblem) : Compare
    }

    val compare = MutableStateFlow<Compare>(Compare.None)

    private var clues: SeriesClues? = null
    private var searchJob: Job? = null
    private var compareJob: Job? = null

    /** Turns Find details on from the not-set-up sheet (AniList and MangaUpdates work at once). */
    fun turnOn() = scope.launch { findDetails.setEnabled(true) }

    /** Searches with the clues; [typed] is what's in the search box when it differs from the series name. */
    fun search(typed: String? = null) {
        searchJob?.cancel()
        searchJob = scope.launch {
            results.value = Results.Searching
            val c = clues ?: cluesFor(series).also { clues = it }
            val text = typed?.trim()?.takeIf { it.isNotEmpty() && it != seriesName }
            results.value = Results.Done(findDetails.search.search(c, text))
        }
    }

    /** Shows the comparison with [match]: its full details, field by field. */
    fun choose(match: Match) {
        compareJob?.cancel()
        compareJob = scope.launch {
            compare.value = Compare.Loading(match)
            compare.value = try {
                val details = findDetails.finder.details(match.series)
                Compare.Ready(match, details, FieldChoice.compare(series, details))
            } catch (e: SourceProblem) {
                Compare.Failed(match, e)
            }
        }
    }

    fun toggle(field: FieldChoice.Field, on: Boolean) {
        val c = compare.value as? Compare.Ready ?: return
        val fields = c.fields.map { if (it.field == field && !it.locked) it.copy(ticked = on) else it }
        compare.value = c.copy(fields = fields)
    }

    fun backToResults() {
        compareJob?.cancel()
        compare.value = Compare.None
    }

    /**
     * What the app knows about the series before searching: its names, links (its own and the first book's,
     * where ComicTagger puts a ComicVine address), year, book count, publisher, writers, and whether it reads
     * like manga or its books are EPUBs.
     */
    private suspend fun cluesFor(series: KomeliaSeries): SeriesClues {
        val firstBook = try {
            bookApi.getBookList(
                allOfBooks { seriesId { isEqualTo(series.id) } },
                pageRequest = KomgaPageRequest(size = 1),
            ).content.firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // the clues just have one fewer
        }
        val m = series.metadata
        return SeriesClues(
            names = (listOf(m.title, series.name) + m.alternateTitles.map { it.title })
                .filter { it.isNotBlank() }.distinct(),
            links = m.links.map { it.url } + firstBook?.metadata?.links.orEmpty().map { it.url },
            year = series.booksMetadata.releaseDate?.year,
            bookCount = series.booksCount,
            publisher = m.publisher.ifBlank { null },
            writers = series.booksMetadata.authors.filter { it.role.equals("writer", true) }.map { it.name },
            kind = when (m.readingDirection) {
                KomgaReadingDirection.RIGHT_TO_LEFT, KomgaReadingDirection.WEBTOON -> SeriesClues.Kind.MANGA
                else -> SeriesClues.Kind.UNKNOWN
            },
            novels = firstBook?.media?.mediaType?.contains("epub") == true,
        )
    }
}
