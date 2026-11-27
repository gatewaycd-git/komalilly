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
import snd.komelia.finder.FinderSource
import snd.komelia.offline.local.DetailsUndoCopy
import snd.komelia.offline.local.LocalSaveProblem
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.UndoCheck
import snd.komelia.finder.Match
import snd.komelia.finder.SearchOutcome
import snd.komelia.finder.SeriesClues
import snd.komelia.finder.SeriesDetails
import snd.komelia.finder.SourceProblem
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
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
    private val seriesApi: KomgaSeriesApi,
    /** Saving on local series; null without the offline part (the web app). */
    private val localDetails: LocalSeriesDetails?,
    initial: KomeliaSeries,
    private val scope: CoroutineScope,
    /** The series' cover changed (saved or undone): drop the cached one so every screen shows the new one. */
    private val onCoverChanged: () -> Unit = {},
) {
    /** The sheet closed: the page goes back to what's saved. */
    fun closed() = FindDetailsPreview.clear(series.id)

    /** The series as it is now: read again after a save or an undo, so the comparison starts from the truth. */
    var series: KomeliaSeries = initial
        private set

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

    /** Whether the series is in a local library: only those can be saved to yet (Komga series: step 5). */
    val canSave = MutableStateFlow(false)

    /** The undo copy of the last save on this series, shown at the top of the sheet. */
    val undoCopy = MutableStateFlow<DetailsUndoCopy?>(null)

    /** The series as it was before Find details first changed it, for Restore default; null when there's none. */
    val originalCopy = MutableStateFlow<DetailsUndoCopy?>(null)

    sealed interface Saving {
        data object Idle : Saving
        data object Working : Saving
        data class Saved(val source: String) : Saving
        data class Failed(val problem: SaveProblem) : Saving
    }

    sealed interface SaveProblem {
        data object FolderMissing : SaveProblem
        data object CantWrite : SaveProblem
        data class Cover(val source: FinderSource, val problem: SourceProblem) : SaveProblem
    }

    val saving = MutableStateFlow<Saving>(Saving.Idle)

    sealed interface Undoing {
        data object Idle : Undoing
        data object Working : Undoing
        /** Something changed since the save: asks before putting the old details back. */
        data class Asking(val check: UndoCheck) : Undoing
        /** Restore default always asks first: it can go back several saves. */
        data class AskingRestore(val original: DetailsUndoCopy) : Undoing
        data class Done(val restored: Boolean) : Undoing
        data class Failed(val problem: SaveProblem) : Undoing
    }

    val undoing = MutableStateFlow<Undoing>(Undoing.Idle)

    init {
        // the page behind the sheet follows the ticked fields
        scope.launch {
            compare.collect { c ->
                if (c is Compare.Ready && saving.value !is Saving.Saved) {
                    val ticked = c.fields.filter { it.ticked && !it.locked && !it.same }.map { it.field }.toSet()
                    FindDetailsPreview.show(
                        series.id,
                        FindDetailsPreview.Preview(
                            metadata = FieldChoice.preview(series, c.details, ticked),
                            coverUrl = c.details.coverUrl.takeIf { FieldChoice.Field.COVER in ticked },
                        ),
                    )
                } else {
                    FindDetailsPreview.clear(series.id)
                }
            }
        }
        scope.launch {
            val local = localDetails ?: return@launch
            canSave.value = local.isLocal(series.id)
            if (canSave.value) reloadCopies(local)
        }
    }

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

    /**
     * Saves the ticked fields (and the cover, fetched first: if that fails nothing is saved) on the local series.
     */
    fun save() {
        val c = compare.value as? Compare.Ready ?: return
        val local = localDetails ?: return
        if (saving.value is Saving.Working) return
        scope.launch {
            saving.value = Saving.Working
            val ticked = c.fields.filter { it.ticked && !it.locked && !it.same }.map { it.field }.toSet()
            val source = c.match.series.source
            val cover = if (FieldChoice.Field.COVER in ticked) {
                try {
                    findDetails.cover(c.details)
                } catch (e: SourceProblem) {
                    saving.value = Saving.Failed(SaveProblem.Cover(source, e))
                    return@launch
                }
            } else null
            saving.value = try {
                local.save(
                    seriesId = series.id,
                    request = FieldChoice.request(series, c.details, ticked),
                    cover = cover,
                    source = source.displayName,
                    sourceUrl = c.match.series.url,
                )
                reloadCopies(local)
                refreshSeries()
                // the page now shows the saved details themselves
                FindDetailsPreview.clear(series.id)
                if (cover != null) onCoverChanged()
                Saving.Saved(source.displayName)
            } catch (e: LocalSaveProblem) {
                Saving.Failed(problemOf(e))
            }
        }
    }

    fun dismissSaveProblem() {
        if (saving.value is Saving.Failed) saving.value = Saving.Idle
    }

    /** Undo: puts back what the series had before the last save; asks first when something changed since. */
    fun undo(force: Boolean = false) {
        val local = localDetails ?: return
        if (undoing.value is Undoing.Working) return
        scope.launch {
            undoing.value = Undoing.Working
            undoing.value = try {
                val check = local.checkUndo(series.id)
                if (!force && !check.isClear) {
                    Undoing.Asking(check)
                } else {
                    local.undo(series.id)
                    afterPutBack(local)
                    Undoing.Done(restored = false)
                }
            } catch (_: LocalSaveProblem.NothingToUndo) {
                reloadCopies(local)
                Undoing.Idle
            } catch (e: LocalSaveProblem) {
                Undoing.Failed(problemOf(e))
            }
        }
    }

    /** Restore default: asks first, then [restore]. */
    fun askRestore() {
        val original = originalCopy.value ?: return
        undoing.value = Undoing.AskingRestore(original)
    }

    /** Puts back what the series had before Find details first changed it, and drops both copies. */
    fun restore() {
        val local = localDetails ?: return
        scope.launch {
            undoing.value = Undoing.Working
            undoing.value = try {
                local.restoreOriginal(series.id)
                afterPutBack(local)
                Undoing.Done(restored = true)
            } catch (_: LocalSaveProblem.NothingToUndo) {
                reloadCopies(local)
                Undoing.Idle
            } catch (e: LocalSaveProblem) {
                Undoing.Failed(problemOf(e))
            }
        }
    }

    /** Restore default is offered when it would go further back than Undo does. */
    fun canRestore(undo: DetailsUndoCopy?, original: DetailsUndoCopy?): Boolean =
        original != null && (undo == null || !undo.first)

    private suspend fun reloadCopies(local: LocalSeriesDetails) {
        undoCopy.value = local.undoCopy(series.id)
        originalCopy.value = local.originalCopy(series.id)
    }

    private suspend fun afterPutBack(local: LocalSeriesDetails) {
        FindDetailsPreview.clear(series.id)
        onCoverChanged()
        reloadCopies(local)
        refreshSeries()
        afterUndo()
        saving.value = Saving.Idle
    }

    private suspend fun refreshSeries() {
        series = try {
            seriesApi.getOneSeries(series.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        clues = null
    }

    /** What's on screen follows the series as undo left it: the comparison redone, or the search run again. */
    private fun afterUndo() {
        val c = compare.value
        when {
            c is Compare.Ready -> compare.value = c.copy(fields = FieldChoice.compare(series, c.details))
            results.value is Results.Done -> search(query.value)
        }
    }

    fun cancelUndo() {
        undoing.value = Undoing.Idle
    }

    private fun problemOf(e: LocalSaveProblem): SaveProblem = when (e) {
        is LocalSaveProblem.FolderMissing -> SaveProblem.FolderMissing
        else -> SaveProblem.CantWrite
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
