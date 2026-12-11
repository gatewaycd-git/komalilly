// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import snd.komelia.finder.BookChange
import snd.komelia.finder.BookClues
import snd.komelia.finder.BookDetailsSaver
import snd.komelia.finder.Confidence
import snd.komelia.finder.FindDetails
import snd.komelia.finder.GateUsage
import snd.komelia.finder.SourceProblem
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komelia.offline.local.DetailsSaver
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesId

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.finddetails.FindDetailsRunViewModel")

/**
 * The library run's screens (step 8): starting it for a library, and the review list with one Save and one Undo for
 * every ticked series (and, when asked, their books that match well). Each series is saved through the same saver
 * as the sheet, so it gets its own undo copy too.
 */
class FindDetailsRunViewModel(
    val run: FindDetailsRun,
    private val findDetails: FindDetails,
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    /** The series' saver (local or Komga), or null when it can't be saved right now (Komga offline, not an admin). */
    private val saverFor: suspend (KomgaSeriesId) -> DetailsSaver?,
    private val bookSaver: BookDetailsSaver,
    private val scope: CoroutineScope,
) {
    val state get() = run.state
    val waiting get() = run.waiting

    /** ComicVine's hourly allowance, for the start window's estimate. */
    val usage = MutableStateFlow<GateUsage?>(null)

    sealed interface Saving {
        data object Idle : Saving
        data class Working(val done: Int, val total: Int) : Saving
        /**
         * [saved] series written; [skipped] couldn't be (each keeps what it had). [keptInApp]: some were Komga's,
         * whose undo is kept in the app (lost on an uninstall).
         */
        data class Saved(
            val saved: Int,
            val books: Int,
            val skipped: Int,
            val keptInApp: Boolean = false,
            /** Covers asked for that the source couldn't give (the rest of the series was still saved). */
            val coversMissed: Int = 0,
        ) : Saving
        data class Undone(val count: Int, val skipped: Int) : Saving
    }

    private val mutableSaving = MutableStateFlow<Saving>(Saving.Idle)
    val saving: StateFlow<Saving> = mutableSaving

    init {
        scope.launch {
            run.load()
            usage.value = runCatching { findDetails.comicVineUsage() }.getOrNull()
        }
    }

    /** [seriesId] as it is now, for its own Find details window opened from the list; null when it can't be read. */
    suspend fun series(seriesId: String): KomeliaSeries? =
        runCatching { seriesApi.getOneSeries(KomgaSeriesId(seriesId)) }.getOrNull()

    /** Starts the run over [series] ([onlyEmpty]: those with no summary yet). */
    fun start(
        series: List<KomeliaSeries>,
        label: String,
        onlyEmpty: Boolean,
        withBooks: Boolean,
        withCovers: Boolean = false,
    ) {
        val chosen = series.filter { !onlyEmpty || it.metadata.summary.isBlank() }
        run.start(label, chosen.map { it.id to it.metadata.title }, withBooks, withCovers)
        mutableSaving.value = Saving.Idle
    }

    /** [libraryId]'s series, sorted by title. */
    suspend fun librarySeries(libraryId: KomgaLibraryId): List<KomeliaSeries> = seriesApi.getSeriesList(
        allOfSeries { library { isEqualTo(libraryId) } },
        null,
        KomgaPageRequest(size = MAX_SERIES),
    ).content.sortedBy { it.metadata.titleSort.lowercase() }

    /**
     * Saves every ticked series' details (the fields it has empty, as the sheet ticks them; the cover found when the
     * run asked for covers) and, when the run asked for books, its books that match well. A series that can't be saved
     * is skipped and keeps what it had.
     */
    fun save() {
        val s = state.value ?: return
        if (mutableSaving.value is Saving.Working) return
        val ticked = s.items.filter { it.ticked && it.match != null }
        scope.launch {
            var books = 0
            var skipped = 0
            var keptInApp = false
            var coversMissed = 0
            val saved = mutableListOf<String>()
            ticked.forEachIndexed { i, item ->
                mutableSaving.value = Saving.Working(i, ticked.size)
                try {
                    val one = saveOne(item, s.withBooks, s.withCovers)
                    books += one.books
                    if (one.coverMissed) coversMissed++
                    saved += item.seriesId
                    if (saverFor(KomgaSeriesId(item.seriesId)) !is snd.komelia.offline.local.LocalSeriesDetails) {
                        keptInApp = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.warn { "Find details run: saving ${item.title} failed (${e::class.simpleName})" }
                    skipped++
                }
            }
            run.saved(saved)
            mutableSaving.value = Saving.Saved(saved.size, books, skipped, keptInApp, coversMissed)
        }
    }

    private data class SavedOne(val books: Int, val coverMissed: Boolean)

    /** Saves one series (its cover too when asked, and its good books); says how many books were saved. */
    private suspend fun saveOne(item: FindDetailsRun.Item, withBooks: Boolean, withCover: Boolean): SavedOne {
        val id = KomgaSeriesId(item.seriesId)
        val saver = saverFor(id) ?: throw DetailsSaveProblem.NotAllowed()
        val match = checkNotNull(item.match).toSourceSeries()
        val series = seriesApi.getOneSeries(id)
        val details = findDetails.finder.details(match)
        val collected = seriesCluesOf(series, bookApi).collectedBooks
        val ticked = FieldChoice.compare(series, details, collected)
            .filter { it.ticked && !it.locked && !it.same && it.field != FieldChoice.Field.COVER }
            .map { it.field }.toSet()
        // fork (10 Dec): the cover found, when the run asked for covers; one the source can't give is left out and
        // counted (said after the save), the rest of the series is still saved
        val wantsCover = withCover && details.coverUrl != null
        val cover = if (wantsCover) {
            try {
                findDetails.cover(details)
            } catch (e: SourceProblem) {
                val kind = e::class.simpleName
                logger.warn { "Find details run: the cover of ${item.title} couldn't be fetched ($kind)" }
                null
            }
        } else null
        if (ticked.isNotEmpty() || cover != null) {
            saver.save(
                seriesId = id,
                request = FieldChoice.request(series, details, ticked),
                cover = cover,
                source = match.source.displayName,
                sourceUrl = match.url,
                seen = series.metadata,
            )
        }
        val coverMissed = wantsCover && cover == null
        if (!withBooks || !findDetails.finder.knowsBooks(match.source)) return SavedOne(0, coverMissed)
        return SavedOne(saveBooks(id, match), coverMissed)
    }

    private suspend fun saveBooks(seriesId: KomgaSeriesId, match: snd.komelia.finder.SourceSeries): Int {
        val list = bookApi.getBookList(
            allOfBooks { seriesId { isEqualTo(seriesId) } },
            pageRequest = KomgaPageRequest(size = MAX_SERIES),
        ).content
        val clues = list.map {
            BookClues(it.id.value, it.metadata.number, it.metadata.title, it.metadata.releaseDate?.year,
                it.media.pagesCount)
        }
        val byId = list.associateBy { it.id.value }
        val changes = findDetails.books.match(match, clues).matches
            .filter { it.quality == Confidence.GOOD && it.candidate != null }
            .mapNotNull { m ->
                val book = byId.getValue(m.book.id)
                val details = findDetails.books.details(checkNotNull(m.candidate))
                val take = BookChoice.compare(book.metadata, details)
                    .filter { it.ticked && !it.locked && !it.same && it.field != BookChoice.Field.COVER }
                    .map { it.field }.toSet()
                if (take.isEmpty()) null else BookChange(
                    bookId = book.id,
                    request = BookChoice.request(book.metadata, details, take, match.source.displayName),
                    seen = book.metadata,
                )
            }
        if (changes.isNotEmpty()) bookSaver.save(seriesId, changes, match.source.displayName)
        return changes.size
    }

    /** From the "put back" note, to the list again (to tick and save something else). */
    fun lookAgain() {
        if (mutableSaving.value is Saving.Undone) mutableSaving.value = Saving.Idle
    }

    /** Puts back every series (and its books) the last Save wrote. */
    fun undo() {
        val s = state.value ?: return
        if (mutableSaving.value is Saving.Working) return
        scope.launch {
            var undone = 0
            var skipped = 0
            s.saved.forEachIndexed { i, raw ->
                mutableSaving.value = Saving.Working(i, s.saved.size)
                val id = KomgaSeriesId(raw)
                try {
                    runCatching { bookSaver.undo(id) }
                        .onFailure { if (it !is DetailsSaveProblem.NothingToUndo) throw it }
                    (saverFor(id) ?: throw DetailsSaveProblem.NotAllowed()).undo(id)
                    undone++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: DetailsSaveProblem.NothingToUndo) {
                    undone++
                } catch (e: Exception) {
                    logger.warn { "Find details run: undo of $raw failed (${e::class.simpleName})" }
                    skipped++
                }
            }
            run.saved(emptyList())
            // put back: unticked, so the list doesn't invite saving them again
            s.saved.forEach { run.tick(it, false) }
            mutableSaving.value = Saving.Undone(undone, skipped)
        }
    }

    private companion object {
        const val MAX_SERIES = 2000
    }
}
