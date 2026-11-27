// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import snd.komelia.finder.BookCandidate
import snd.komelia.finder.BookChange
import snd.komelia.finder.BookClues
import snd.komelia.finder.BookDetailsSaver
import snd.komelia.finder.BookNames
import snd.komelia.finder.BookReason
import snd.komelia.finder.BookUndo
import snd.komelia.finder.BooksUndoCopy
import snd.komelia.finder.Confidence
import snd.komelia.finder.FindDetails
import snd.komelia.finder.FinderSource
import snd.komelia.finder.GateUsage
import snd.komelia.finder.IssueDetails
import snd.komelia.finder.OwnEntryMatching
import snd.komelia.finder.SeriesClues
import snd.komelia.finder.SourceProblem
import snd.komelia.finder.SourceSeries
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Duration.Companion.seconds

/**
 * Find details book by book, for a series matched to a source that knows books (ComicVine): the series' books, each
 * with what it matches; "Pick another"; one book's comparison; one Save and one Undo for all the ticked books.
 * With [onlyBook] (opened from a book's own menu) the list holds just that book, and it opens on its comparison.
 */
class FindDetailsBooksViewModel(
    private val findDetails: FindDetails,
    private val bookApi: KomgaBookApi,
    private val saver: BookDetailsSaver,
    val seriesId: KomgaSeriesId,
    /** The entry the series is linked to; null: each book is its own entry (an event collected as one series). */
    val match: SourceSeries?,
    /** Why the books can't be saved right now (offline, not an admin), or null when they can. */
    val saveBlock: StateFlow<FindDetailsSheetViewModel.SaveBlock?>,
    private val scope: CoroutineScope,
    private val onlyBook: KomgaBookId? = null,
    /**
     * [onlyBook] found its own entry (its series is several ComicVine entries, like an event): it is matched alone,
     * as this issue of [match] (from its title, "1 of Three"; 1 for a one-shot).
     */
    private val ownEntryNumber: String? = null,
    /** The books' covers changed (saved or undone): drop the cached ones so every screen shows the new ones. */
    private val onCoversChanged: () -> Unit = {},
) {
    /** Where the details come from (ComicVine: the only source that knows books one by one). */
    val source: FinderSource get() = match?.source ?: FinderSource.COMICVINE

    /** Each book looks for its own entry: the series is several entries (an event collected as one series). */
    val eachOwnEntry: Boolean get() = match == null

    /** Opened from a book's own menu: one book, compared straight away and saved from there. */
    val single: Boolean get() = onlyBook != null

    /** A book and what it's matched to; [ticked]: its details are taken on Save. */
    data class Row(
        val book: KomeliaBook,
        val candidate: BookCandidate?,
        val quality: Confidence?,
        val reasons: List<BookReason>,
        val ticked: Boolean,
        /** Has details saved by Find details already (in the undo copy): starts unticked. */
        val saved: Boolean = false,
        /** Each book its own entry: the entry this book was found in. */
        val entry: SourceSeries? = null,
        /** Each book its own entry: looking it up failed (said on its row; Pick another… tries again). */
        val problem: SourceProblem? = null,
    )

    sealed interface Books {
        data object Loading : Books
        /** Each book its own entry: [done] of [total] looked up so far; [waiting]: ComicVine's hour is used up. */
        data class Searching(val done: Int, val total: Int, val waiting: Boolean = false) : Books
        data class Ready(
            val rows: List<Row>,
            val collected: Boolean,
            val candidates: List<BookCandidate>,
            /** Collected editions are there to switch to (or back from). */
            val canSwitch: Boolean,
        ) : Books
        data class Failed(val problem: SourceProblem) : Books
    }

    val books = MutableStateFlow<Books>(Books.Loading)

    /** The fields taken for every ticked book (where the book has nothing yet; the title and cover when chosen). */
    val fields = MutableStateFlow(DEFAULT_FIELDS)

    /** One book's comparison, open. */
    sealed interface Open {
        data class Loading(val bookId: KomgaBookId) : Open
        data class Ready(
            val bookId: KomgaBookId,
            val details: IssueDetails,
            val choices: List<BookChoice>,
            /** Which of [IssueDetails.covers] to take. */
            val cover: Int,
        ) : Open
        data class Failed(val bookId: KomgaBookId, val problem: SourceProblem) : Open
    }

    val open = MutableStateFlow<Open?>(null)

    /** The book whose match is being picked by hand ("Pick another"). */
    val picking = MutableStateFlow<KomgaBookId?>(null)

    sealed interface Saving {
        data object Idle : Saving
        /** Undo put the books back: the window says so and stops there, rather than offering to save them again. */
        data object Undone : Saving
        data object Working : Saving
        data class Saved(val count: Int, val coverTooBig: Boolean = false) : Saving
        data class Failed(val problem: FindDetailsSheetViewModel.SaveProblem) : Saving
    }

    val saving = MutableStateFlow<Saving>(Saving.Idle)
    val undoCopy = MutableStateFlow<BooksUndoCopy?>(null)
    val undoing = MutableStateFlow(false)
    val undoProblem = MutableStateFlow<FindDetailsSheetViewModel.SaveProblem?>(null)

    /** The last Undo put the books back: said above the list. */
    val undone = MutableStateFlow(false)

    /** The books are Komga's: their undo copy is kept in the app, and goes with it on an uninstall. */
    val keptInApp = MutableStateFlow(false)

    /** Opened from a book's own menu: that book's part of the undo copy, when it has details saved. */
    val bookUndo = MutableStateFlow<BookUndo?>(null)

    /** ComicVine's hourly allowance, refreshed every second while the books are shown. */
    val usage = MutableStateFlow<GateUsage?>(null)

    /** What each book's comparison was set to by hand: its fields and cover. */
    private val chosen = mutableMapOf<KomgaBookId, Pair<Set<BookChoice.Field>, Int>>()
    private val detailsCache = mutableMapOf<BookCandidate, IssueDetails>()
    private var loadJob: Job? = null

    init {
        load(collected = null)
        scope.launch {
            keptInApp.value = runCatching { saver.keptInApp(seriesId) }.getOrDefault(false)
            refreshUndo()
        }
        scope.launch {
            while (true) {
                usage.value = runCatching { findDetails.comicVineUsage() }.getOrNull()
                delay(1.seconds)
            }
        }
    }

    /** Matches the books again: [collected] true or false is the switch between collected editions and issues. */
    fun load(collected: Boolean?) {
        loadJob?.cancel()
        val linked = match
        if (linked == null) {
            loadJob = scope.launch { books.value = loadEach() }
            return
        }
        loadJob = scope.launch {
            books.value = Books.Loading
            books.value = try {
                // which books already have details saved, before the ticks are decided
                undoCopy.value = runCatching { saver.undoCopy(seriesId) }.getOrNull()
                // a book in its own entry is matched alone: the series' other books belong to other entries
                val list = seriesBooks().filter { ownEntryNumber == null || it.id == onlyBook }
                val clues = list.map { b ->
                    BookClues(
                        id = b.id.value,
                        number = ownEntryNumber ?: b.metadata.number,
                        title = b.metadata.title,
                        year = b.metadata.releaseDate?.year,
                        pages = b.media.pagesCount,
                    )
                }
                val m = findDetails.books.match(linked, clues, collected)
                val byId = list.associateBy { it.id.value }
                Books.Ready(
                    rows = m.matches.map { bm ->
                        Row(
                            book = byId.getValue(bm.book.id),
                            candidate = bm.candidate,
                            quality = bm.quality,
                            reasons = bm.reasons,
                            // a maybe starts unticked, and so does a book already given details
                            ticked = bm.quality == Confidence.GOOD && !isSaved(byId.getValue(bm.book.id)),
                            saved = isSaved(byId.getValue(bm.book.id)),
                        )
                    },
                    collected = m.collected,
                    candidates = m.candidates,
                    canSwitch = m.collected || findDetails.books.hasCollectedEditions(linked),
                )
            } catch (e: SourceProblem) {
                Books.Failed(e)
            }
            onlyBook?.let { openBook(it) }
        }
    }

    private suspend fun seriesBooks(): List<KomeliaBook> {
        val all = bookApi.getBookList(
            allOfBooks { seriesId { isEqualTo(seriesId) } },
            pageRequest = KomgaPageRequest(size = MAX_BOOKS),
        ).content.sortedBy { it.metadata.numberSort }
        return if (onlyBook == null) all else all.filter { it.id == onlyBook }
    }

    fun tick(bookId: KomgaBookId, on: Boolean) = updateRow(bookId) { it.copy(ticked = on && it.candidate != null) }

    fun toggleField(field: BookChoice.Field, on: Boolean) {
        fields.value = if (on) fields.value + field else fields.value - field
    }

    /** "Pick another": [candidate] for the book, or null for "None of these" (the book is left as it is). */
    fun pick(bookId: KomgaBookId, candidate: BookCandidate?) {
        updateRow(bookId) {
            it.copy(candidate = candidate, quality = null, reasons = emptyList(), ticked = candidate != null)
        }
        chosen.remove(bookId)
        picking.value = null
        if (open.value != null) openBook(bookId)
    }

    /** Opens [bookId]'s comparison: its matched entry's details, field by field. */
    fun openBook(bookId: KomgaBookId) {
        val row = row(bookId) ?: return
        val candidate = row.candidate ?: run { picking.value = bookId; return }
        scope.launch {
            open.value = Open.Loading(bookId)
            open.value = try {
                val details = detailsOf(candidate)
                val (picked, cover) = chosen[bookId] ?: Pair(defaultTicks(row.book, details), 0)
                val choices = BookChoice.compare(comparable(row.book), details)
                    .map { it.copy(ticked = it.field in picked) }
                Open.Ready(bookId, details, choices, cover)
            } catch (e: SourceProblem) {
                Open.Failed(bookId, e)
            }
        }
    }

    fun closeBook() {
        open.value = null
    }

    fun toggleBookField(field: BookChoice.Field, on: Boolean) {
        val o = open.value as? Open.Ready ?: return
        val choices = o.choices.map { if (it.field == field && !it.locked) it.copy(ticked = on) else it }
        open.value = o.copy(choices = choices)
        chosen[o.bookId] = choices.filter { it.ticked }.map { it.field }.toSet() to o.cover
    }

    fun chooseCover(index: Int) {
        val o = open.value as? Open.Ready ?: return
        val choices = o.choices.map { if (it.field == BookChoice.Field.COVER) it.copy(ticked = true) else it }
        open.value = o.copy(cover = index, choices = choices)
        chosen[o.bookId] = choices.filter { it.ticked }.map { it.field }.toSet() to index
    }

    /** Saves the ticked books' details (and chosen covers), all with one undo copy. */
    fun save() {
        val ready = books.value as? Books.Ready ?: return
        if (saving.value is Saving.Working || saveBlock.value != null) return
        scope.launch {
            saving.value = Saving.Working
            undone.value = false
            saving.value = try {
                // one book: its own window is the tick
                val changes = ready.rows.filter { (it.ticked || single) && it.candidate != null }
                    .mapNotNull { changeFor(it) }
                val tooBig = saveRetryingWithoutCovers(changes)
                afterChange()
                Saving.Saved(changes.size, coverTooBig = tooBig)
            } catch (e: SourceProblem) {
                Saving.Failed(FindDetailsSheetViewModel.SaveProblem.Cover(source, e))
            } catch (e: DetailsSaveProblem) {
                Saving.Failed(problemOf(e))
            }
        }
    }

    /** Komga's upload limit: everything was put back, so the details are saved again without the covers. */
    private suspend fun saveRetryingWithoutCovers(changes: List<BookChange>): Boolean {
        try {
            saver.save(seriesId, changes, source.displayName)
            return false
        } catch (e: DetailsSaveProblem.Refused) {
            if (e.status != HTTP_TOO_LARGE || changes.none { it.cover != null }) throw e
            saver.save(seriesId, changes.map { it.copy(cover = null) }, source.displayName)
            return true
        }
    }

    /** The change for one ticked book, or null when nothing is to be taken for it. */
    private suspend fun changeFor(row: Row): BookChange? {
        val candidate = row.candidate ?: return null
        val details = detailsOf(candidate)
        val (picked, coverIndex) = chosen[row.book.id] ?: Pair(defaultTicks(row.book, details), 0)
        val available = BookChoice.compare(comparable(row.book), details).filter { !it.locked && !it.same }
        val take = available.map { it.field }.filter { it in picked }.toSet()
        if (take.isEmpty()) return null
        val cover = if (BookChoice.Field.COVER in take) {
            details.covers.getOrNull(coverIndex)?.let { findDetails.bookCover(source, it) }
        } else null
        return BookChange(
            bookId = row.book.id,
            request = BookChoice.request(
                row.book.metadata, details, take - BookChoice.Field.COVER, source.displayName,
            ),
            cover = cover,
            seen = row.book.metadata,
        )
    }

    /** What a book takes when its comparison wasn't opened: the default ticks, within the chosen fields. */
    private fun defaultTicks(book: KomeliaBook, details: IssueDetails): Set<BookChoice.Field> {
        val wanted = fields.value
        return BookChoice.compare(comparable(book), details)
            .filter { c -> c.field in wanted && !c.locked && (c.ticked || c.field in ALWAYS_WHEN_CHOSEN) }
            .map { it.field }
            .toSet()
    }

    fun undo() {
        if (undoing.value || saveBlock.value != null) return
        scope.launch {
            undoing.value = true
            undoProblem.value = try {
                // from a book's own menu just that book goes back; the others saved with it keep their undo
                if (onlyBook != null) saver.undoBook(seriesId, onlyBook) else saver.undo(seriesId)
                afterChange()
                saving.value = Saving.Undone
                undone.value = true
                null
            } catch (_: DetailsSaveProblem.NothingToUndo) {
                refreshUndo()
                null
            } catch (e: DetailsSaveProblem) {
                problemOf(e)
            }
            undoing.value = false
        }
    }

    /** From the "put back" screen, to the books (or the book) again. */
    fun lookAgain() {
        if (saving.value is Saving.Undone) saving.value = Saving.Idle
    }

    fun dismissProblem() {
        if (saving.value is Saving.Failed) saving.value = Saving.Idle
    }

    /** The book whose own entry is being searched for ("Pick another…" when each book is its own entry). */
    val searchingFor = MutableStateFlow<KomgaBookId?>(null)

    /** Each book its own entry: every book's title searched in turn, and the book matched in what it found. */
    private suspend fun loadEach(): Books {
        books.value = Books.Loading
        undoCopy.value = runCatching { saver.undoCopy(seriesId) }.getOrNull()
        val list = try {
            seriesBooks()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Books.Failed(e as? SourceProblem ?: SourceProblem.Offline())
        }
        val rows = list.mapIndexed { i, b ->
            books.value = Books.Searching(i, list.size)
            // ComicVine's hour used up: wait for the next lookup (the usage line counts down), then the same book
            var row: Row? = null
            while (row == null) {
                try {
                    row = rowInOwnEntry(b, null)
                } catch (_: SourceProblem.RateLimited) {
                    books.value = Books.Searching(i, list.size, waiting = true)
                    val wait = runCatching { findDetails.comicVineUsage().nextFreeIn }.getOrNull() ?: RATE_WAIT
                    delay(wait.coerceAtLeast(MIN_RATE_WAIT))
                    books.value = Books.Searching(i, list.size)
                }
            }
            row
        }
        return Books.Ready(rows, collected = false, candidates = emptyList(), canSwitch = false)
    }

    /**
     * [book] matched in [entry], or in the best entry its title finds: Good only when both the entry and the issue
     * are; a book nothing is found for is left unmatched (Pick another… searches by hand). Throws
     * [SourceProblem.RateLimited] when ComicVine's hour is used up; any other failure is kept on the row.
     */
    private suspend fun rowInOwnEntry(book: KomeliaBook, entry: SourceSeries?): Row {
        val saved = isSaved(book)
        val name = BookNames.forSearch(book.metadata.title)
        val unmatched = Row(book, null, null, emptyList(), ticked = false, saved = saved)
        return try {
            val found = if (entry != null) null else findDetails.search.search(
                SeriesClues(names = listOf(name.text), year = name.year),
                only = findDetails.finder.bookSources,
            )
            // a search reports a source's failure instead of throwing it
            found?.problems?.firstOrNull()?.let { if (found.matches.isEmpty()) throw it.problem }
            val picked = found?.let { OwnEntryMatching.pick(name, it.matches) }
            val e = entry ?: picked?.series ?: return unmatched
            val clues = BookClues(
                id = book.id.value,
                number = name.number ?: "1",
                title = book.metadata.title,
                year = book.metadata.releaseDate?.year,
                pages = book.media.pagesCount,
            )
            val m = findDetails.books.match(e, listOf(clues)).matches.firstOrNull() ?: return unmatched
            val quality = OwnEntryMatching.quality(OwnEntryMatching.entryIsSure(name, picked), m)
            Row(book, m.candidate, quality, m.reasons, ticked = quality == Confidence.GOOD && !saved, saved, e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SourceProblem.RateLimited) {
            throw e
        } catch (e: SourceProblem) {
            unmatched.copy(problem = e)
        }
    }

    /** The search behind "Pick another…" when each book is its own entry: choosing an entry re-matches the book. */
    fun entrySearch(bookId: KomgaBookId, scope: CoroutineScope): FindDetailsBookSearch? {
        val row = (books.value as? Books.Ready)?.rows?.firstOrNull { it.book.id == bookId } ?: return null
        return FindDetailsBookSearch(row.book, findDetails, open = { entry, _ -> useEntry(bookId, entry); null }, scope)
    }

    /** "Pick another…" when each book is its own entry: [bookId] matched in [entry], chosen from a search. */
    fun useEntry(bookId: KomgaBookId, entry: SourceSeries) {
        searchingFor.value = null
        val ready = books.value as? Books.Ready ?: return
        val row = ready.rows.firstOrNull { it.book.id == bookId } ?: return
        scope.launch {
            val fresh = try {
                rowInOwnEntry(row.book, entry).let { it.copy(ticked = it.candidate != null) }
            } catch (e: SourceProblem.RateLimited) {
                row.copy(problem = e)
            }
            val now = books.value as? Books.Ready ?: return@launch
            books.value = now.copy(rows = now.rows.map { if (it.book.id == bookId) fresh else it })
            chosen.remove(bookId)
        }
    }

    /** The book's undo entry, found by its file (ids change on a reinstall). */
    private fun undoEntryOf(book: KomeliaBook): BookUndo? = undoCopy.value?.books?.firstOrNull { it.file == book.url }

    private fun isSaved(book: KomeliaBook) = undoEntryOf(book) != null

    /** The book's details for a comparison: Find details' own locks taken off, so they can be replaced. */
    private fun comparable(book: KomeliaBook): KomgaBookMetadata {
        val e = undoEntryOf(book) ?: return book.metadata
        return BookChoice.withoutOwnLocks(book.metadata, e.fields.filter { it !in e.before.locked }.toSet())
    }

    private suspend fun refreshUndo() {
        undoCopy.value = runCatching { saver.undoCopy(seriesId) }.getOrNull()
        bookUndo.value = onlyBook?.let { id -> runCatching { saver.undoOf(seriesId, id) }.getOrNull() }
    }

    private suspend fun afterChange() {
        refreshUndo()
        onCoversChanged()
        // the books as they are now, so the comparison starts from the truth
        val fresh = runCatching { seriesBooks() }.getOrNull()?.associateBy { it.id } ?: return
        val ready = books.value as? Books.Ready ?: return
        books.value = ready.copy(
            rows = ready.rows.map { r ->
                val book = fresh[r.book.id] ?: r.book
                val saved = isSaved(book)
                // just saved: unticked, so a second Save doesn't go over them again; just put back: ticked as at
                // the start (a good match)
                val ticked = when {
                    saved -> false
                    r.saved -> r.quality == Confidence.GOOD && r.candidate != null
                    else -> r.ticked
                }
                r.copy(book = book, saved = saved, ticked = ticked)
            },
        )
        chosen.clear()
        open.value = null
        // a book's own sheet shows its comparison again, from the details it has now
        onlyBook?.let { openBook(it) }
    }

    private suspend fun detailsOf(candidate: BookCandidate): IssueDetails =
        detailsCache[candidate] ?: findDetails.books.details(candidate).also { detailsCache[candidate] = it }

    private fun row(bookId: KomgaBookId) = (books.value as? Books.Ready)?.rows?.firstOrNull { it.book.id == bookId }

    private fun updateRow(bookId: KomgaBookId, change: (Row) -> Row) {
        val ready = books.value as? Books.Ready ?: return
        books.value = ready.copy(rows = ready.rows.map { if (it.book.id == bookId) change(it) else it })
    }

    private fun problemOf(e: DetailsSaveProblem): FindDetailsSheetViewModel.SaveProblem = when (e) {
        is DetailsSaveProblem.ServerUnreachable -> FindDetailsSheetViewModel.SaveProblem.ServerUnreachable
        is DetailsSaveProblem.NotAllowed -> FindDetailsSheetViewModel.SaveProblem.NotAllowed
        is DetailsSaveProblem.ChangedOnServer -> FindDetailsSheetViewModel.SaveProblem.ChangedOnServer
        is DetailsSaveProblem.PartlySaved -> FindDetailsSheetViewModel.SaveProblem.PartlySaved
        is DetailsSaveProblem.FolderMissing -> FindDetailsSheetViewModel.SaveProblem.FolderMissing
        is DetailsSaveProblem.Refused ->
            if (e.status == HTTP_TOO_LARGE) FindDetailsSheetViewModel.SaveProblem.CoverTooBig
            else FindDetailsSheetViewModel.SaveProblem.Refused(e.status)
        else -> FindDetailsSheetViewModel.SaveProblem.CantWrite
    }

    private companion object {
        val RATE_WAIT = 60.seconds
        val MIN_RATE_WAIT = 5.seconds
        const val MAX_BOOKS = 1000
        const val HTTP_TOO_LARGE = 413
        val DEFAULT_FIELDS = setOf(
            BookChoice.Field.SUMMARY, BookChoice.Field.RELEASE_DATE, BookChoice.Field.PEOPLE, BookChoice.Field.LINK,
        )

        /** Never ticked by default (they replace what the book has), but taken when the user chose them. */
        val ALWAYS_WHEN_CHOSEN = setOf(BookChoice.Field.TITLE, BookChoice.Field.COVER)
    }
}
