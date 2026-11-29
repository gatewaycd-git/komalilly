// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.finder.FindDetails
import snd.komelia.finder.FinderSource
import snd.komelia.offline.local.DetailsUndoCopy
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komelia.offline.local.DetailsSaver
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
    /** Saving on Komga series; null without a place for its copies (the web app). */
    private val komgaDetails: DetailsSaver?,
    /** Why a Komga series can't be saved to right now (offline, not an admin), or null when it can. */
    private val komgaBlock: StateFlow<SaveBlock?>,
    initial: KomeliaSeries,
    private val scope: CoroutineScope,
    /** The series' cover changed (saved or undone): drop the cached one so every screen shows the new one. */
    private val onCoverChanged: () -> Unit = {},
    /** The series' books saved with it (the Books tab): put back by the series' Undo too. Null in the web app. */
    private val books: snd.komelia.finder.BookDetailsSaver? = null,
) {
    /** The sheet closed: the page goes back to what's saved. */
    fun closed() = FindDetailsPreview.clear(series.id)

    /** The series as it is now: read again after a save or an undo, so the comparison starts from the truth. */
    var series: KomeliaSeries = initial
        private set

    /** On with a source to ask; otherwise the sheet explains what's missing ([isOn]: just no source yet). */
    val enabled: StateFlow<Boolean> = findDetails.ready.stateIn(scope, SharingStarted.Eagerly, false)
    val isOn: StateFlow<Boolean> = findDetails.enabled.stateIn(scope, SharingStarted.Eagerly, false)

    /** What the search box says: the cleaned-up series name to start with. */
    // a series named only "Volume 01 (2014)" starts from the folder it sits in
    private val seriesName = snd.komelia.finder.SeriesNames.clean(
        snd.komelia.finder.SeriesNames.searchNames(series.metadata.title, series.name, series.url).firstOrNull()
            ?: series.metadata.title,
    ).text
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

    /** Why Save is off for this series, or null when it can be saved (a local series, or Komga as an admin). */
    val saveBlock = MutableStateFlow<SaveBlock?>(SaveBlock.NOT_AVAILABLE)

    enum class SaveBlock { NOT_AVAILABLE, OFFLINE, NOT_ADMIN }

    /** The local or Komga saver for this series, once known. */
    private var saver: DetailsSaver? = null

    /** How many sources the last search asked (each switched-on one). */
    var askedSources: Int = FinderSource.entries.size
        private set

    /** A Komga series: its copies are kept on this device, not next to the books. */
    val isKomga: Boolean get() = saver != null && saver !is LocalSeriesDetails

    /** The undo copy of the last save on this series, shown at the top of the sheet. */
    val undoCopy = MutableStateFlow<DetailsUndoCopy?>(null)

    /** The series as it was before Find details first changed it, for Restore default; null when there's none. */
    val originalCopy = MutableStateFlow<DetailsUndoCopy?>(null)

    sealed interface Saving {
        data object Idle : Saving
        data object Working : Saving
        /**
         * Saved; [coverSkipped] when the cover was left as it was: it couldn't be fetched ([SaveProblem.Cover]) or
         * the server wouldn't take one that big ([SaveProblem.CoverTooBig]).
         */
        data class Saved(val source: String, val coverSkipped: SaveProblem? = null) : Saving
        data class Failed(val problem: SaveProblem) : Saving
    }

    sealed interface SaveProblem {
        data object FolderMissing : SaveProblem
        data object CantWrite : SaveProblem
        data object ServerUnreachable : SaveProblem
        /** Komga answered with an error ([status]); the log has what it said. */
        data class Refused(val status: Int) : SaveProblem
        data object NotAllowed : SaveProblem
        data object ChangedOnServer : SaveProblem
        data object PartlySaved : SaveProblem
        /** Undo or restore on a Komga series while offline: it waits for the server, never touches the downloads. */
        data object NeedsServer : SaveProblem
        data class Cover(val source: FinderSource, val problem: SourceProblem) : SaveProblem
        /** Komga turned the cover down as too big (HTTP 413: its upload limit). */
        data object CoverTooBig : SaveProblem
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

    /** How many of the series' books have details saved by Find details (Undo puts them back with the series). */
    val booksSaved = MutableStateFlow(0)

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
            val local = localDetails?.takeIf { it.isLocal(series.id) }
            if (local != null) {
                saver = local
                saveBlock.value = null
                reloadCopies(local)
                return@launch
            }
            val komga = komgaDetails ?: return@launch
            saver = komga
            launch { komgaBlock.collect { saveBlock.value = it } }
            runCatching { reloadCopies(komga) }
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
            askedSources = findDetails.sources.first().size
            results.value = Results.Done(findDetails.search.search(c, text))
        }
    }

    /** Shows the comparison with [match]: its full details, field by field. */
    fun choose(match: Match) {
        compareJob?.cancel()
        compareJob = scope.launch {
            compare.value = Compare.Loading(match)
            // the clues say whether the books are collected editions (a linked match can come without a search)
            if (clues == null) clues = cluesFor(series)
            compare.value = try {
                val details = findDetails.finder.details(match.series)
                Compare.Ready(match, details, compareWith(details))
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
        val saver = saver ?: return
        if (saving.value is Saving.Working || saveBlock.value != null) return
        scope.launch {
            saving.value = Saving.Working
            val ticked = c.fields.filter { it.ticked && !it.locked && !it.same }.map { it.field }.toSet()
            val source = c.match.series.source
            val (cover, coverSkipped) = fetchCover(c, ticked)
            if (coverSkipped != null && ticked == setOf(FieldChoice.Field.COVER)) {
                saving.value = Saving.Failed(coverSkipped)
                return@launch
            }
            saving.value = try {
                val tooBig = saveRetryingWithoutCover(saver, c, ticked, cover)
                reloadCopies(saver)
                refreshSeries()
                // the page now shows the saved details themselves
                FindDetailsPreview.clear(series.id)
                if (cover != null && !tooBig) onCoverChanged()
                Saving.Saved(source.displayName, if (tooBig) SaveProblem.CoverTooBig else coverSkipped)
            } catch (e: DetailsSaveProblem) {
                afterFailedSave(e, saver)
                Saving.Failed(problemOf(e))
            }
        }
    }

    /**
     * Saves the [ticked] fields and [cover]. When Komga turns the cover down as too big (its upload limit; the save
     * was put back), the rest is saved without it and true is returned. A cover alone that's too big is a failure.
     */
    private suspend fun saveRetryingWithoutCover(
        saver: DetailsSaver,
        c: Compare.Ready,
        ticked: Set<FieldChoice.Field>,
        cover: ByteArray?,
    ): Boolean {
        suspend fun saveWith(cover: ByteArray?) = saver.save(
            seriesId = series.id,
            request = FieldChoice.request(series, c.details, ticked),
            cover = cover,
            source = c.match.series.source.displayName,
            sourceUrl = c.match.series.url,
            seen = series.metadata,
        )
        try {
            saveWith(cover)
            return false
        } catch (e: DetailsSaveProblem.Refused) {
            val onlyCover = ticked == setOf(FieldChoice.Field.COVER)
            if (e.status != HTTP_TOO_LARGE || cover == null || onlyCover) throw e
            saveWith(null)
            return true
        }
    }

    /** The ticked cover, fetched; one that can't be is left out with a note, and the rest is still saved. */
    private suspend fun fetchCover(
        c: Compare.Ready,
        ticked: Set<FieldChoice.Field>,
    ): Pair<ByteArray?, SaveProblem.Cover?> {
        if (FieldChoice.Field.COVER !in ticked) return null to null
        return try {
            findDetails.cover(c.details) to null
        } catch (e: SourceProblem) {
            null to SaveProblem.Cover(c.match.series.source, e)
        }
    }

    private suspend fun afterFailedSave(e: DetailsSaveProblem, saver: DetailsSaver) {
        when (e) {
            // look again: the comparison now starts from the series as it is on the server
            is DetailsSaveProblem.ChangedOnServer -> { refreshSeries(); afterUndo() }
            // Undo is offered to put it right once the server answers
            is DetailsSaveProblem.PartlySaved -> runCatching { reloadCopies(saver) }
            else -> {}
        }
    }

    fun dismissSaveProblem() {
        if (saving.value is Saving.Failed) saving.value = Saving.Idle
    }

    /** Undo: puts back what the series had before the last save; asks first when something changed since. */
    fun undo(force: Boolean = false) {
        val local = saver ?: return
        if (undoing.value is Undoing.Working) return
        blockedOnKomga()?.let { undoing.value = Undoing.Failed(it); return }
        scope.launch {
            undoing.value = Undoing.Working
            undoing.value = try {
                val check = local.checkUndo(series.id)
                if (!force && !check.isClear) {
                    Undoing.Asking(check)
                } else {
                    withBooks { local.undo(series.id) }
                    afterPutBack(local)
                    Undoing.Done(restored = false)
                }
            } catch (_: DetailsSaveProblem.NothingToUndo) {
                reloadCopies(local)
                Undoing.Idle
            } catch (e: DetailsSaveProblem) {
                Undoing.Failed(problemOf(e))
            }
        }
    }

    /** Restore default: asks first, then [restore]. */
    fun askRestore() {
        val original = originalCopy.value ?: return
        blockedOnKomga()?.let { undoing.value = Undoing.Failed(it); return }
        undoing.value = Undoing.AskingRestore(original)
    }

    /** Puts back what the series had before Find details first changed it, and drops both copies. */
    fun restore() {
        val local = saver ?: return
        blockedOnKomga()?.let { undoing.value = Undoing.Failed(it); return }
        scope.launch {
            undoing.value = Undoing.Working
            undoing.value = try {
                withBooks { local.restoreOriginal(series.id) }
                afterPutBack(local)
                Undoing.Done(restored = true)
            } catch (_: DetailsSaveProblem.NothingToUndo) {
                reloadCopies(local)
                Undoing.Idle
            } catch (e: DetailsSaveProblem) {
                Undoing.Failed(problemOf(e))
            }
        }
    }

    /**
     * On a Komga series, undo and restore need the server and an admin, as saving does. Offline, the app reads the
     * downloaded copy instead of the server, so going ahead would change the wrong place.
     */
    private fun blockedOnKomga(): SaveProblem? = when {
        !isKomga -> null
        saveBlock.value == SaveBlock.OFFLINE -> SaveProblem.NeedsServer
        saveBlock.value == SaveBlock.NOT_ADMIN -> SaveProblem.NotAllowed
        else -> null
    }

    /** Restore default is offered when it would go further back than Undo does. */
    fun canRestore(undo: DetailsUndoCopy?, original: DetailsUndoCopy?): Boolean =
        original != null && (undo == null || !undo.first)

    private suspend fun reloadCopies(local: DetailsSaver) {
        undoCopy.value = local.undoCopy(series.id)
        originalCopy.value = local.originalCopy(series.id)
        refreshBooksSaved()
    }

    suspend fun refreshBooksSaved() {
        booksSaved.value = runCatching { books?.undoCopy(series.id)?.books?.size }.getOrNull() ?: 0
    }

    /** The series' Undo or Restore default with its books put back first (see BookDetailsSaver.undoWithSeries). */
    private suspend fun withBooks(putBackSeries: suspend () -> Unit) {
        val saver = books ?: return putBackSeries()
        saver.undoWithSeries(series.id, putBackSeries)
    }

    private suspend fun afterPutBack(local: DetailsSaver) {
        FindDetailsPreview.clear(series.id)
        onCoverChanged()
        reloadCopies(local)
        refreshSeries()
        afterUndo()
        saving.value = Saving.Idle
    }

    /**
     * The comparison with [details]. Fields Find details locked itself (changed since before its first save, and not
     * locked then) can be replaced again; locks the user set are kept.
     */
    private fun compareWith(details: SeriesDetails): List<FieldChoice> {
        val original = originalCopy.value
        val own = original?.let { o -> o.fields.filter { it !in o.before.locked }.toSet() }.orEmpty()
        val collected = clues?.collectedBooks == true
        return FieldChoice.compare(FieldChoice.withoutOwnLocks(series, own), details, collected)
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
            c is Compare.Ready -> compare.value = c.copy(fields = compareWith(c.details))
            results.value is Results.Done -> search(query.value)
        }
    }

    fun cancelUndo() {
        undoing.value = Undoing.Idle
    }

    private fun problemOf(e: DetailsSaveProblem): SaveProblem = when (e) {
        is DetailsSaveProblem.FolderMissing -> SaveProblem.FolderMissing
        is DetailsSaveProblem.ServerUnreachable -> SaveProblem.ServerUnreachable
        is DetailsSaveProblem.Refused ->
            if (e.status == HTTP_TOO_LARGE) SaveProblem.CoverTooBig else SaveProblem.Refused(e.status)
        is DetailsSaveProblem.NotAllowed -> SaveProblem.NotAllowed
        is DetailsSaveProblem.ChangedOnServer -> SaveProblem.ChangedOnServer
        is DetailsSaveProblem.PartlySaved -> SaveProblem.PartlySaved
        else -> SaveProblem.CantWrite
    }

    /** A source that knows books one by one (ComicVine) is switched on: each book can look for its own entry. */
    suspend fun canLookUpBooks(): Boolean = findDetails.sources.first().any { knowsBooks(it) }

    /** Whether [source] knows books one by one (only ComicVine does): the Books tab is offered for its matches. */
    fun knowsBooks(source: FinderSource): Boolean = findDetails.finder.knowsBooks(source)

    fun backToResults() {
        compareJob?.cancel()
        compare.value = Compare.None
    }

    /**
     * What the app knows about the series before searching: its names, links (its own and the first book's,
     * where ComicTagger puts a ComicVine address), year, book count, publisher, writers, and whether it reads
     * like manga or its books are EPUBs.
     */
    private suspend fun cluesFor(series: KomeliaSeries): SeriesClues = seriesCluesOf(series, bookApi)
}

/** Komga's answer to an upload over its size limit. */
private const val HTTP_TOO_LARGE = 413
