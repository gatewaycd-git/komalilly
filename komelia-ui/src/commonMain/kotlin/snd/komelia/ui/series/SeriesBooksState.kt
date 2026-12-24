// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import snd.komelia.ui.common.lastPageInstead
import snd.komga.client.search.BookConditionBuilder
import snd.komelia.ui.book.BooksFilterState.BooksSort
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.ui.common.itemlist.letterOf
import snd.komga.client.search.allOfSeries
import kotlinx.coroutines.flow.drop
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.model.BooksLayout
import snd.komelia.ui.LoadState
import snd.komelia.ui.book.BookFilter
import snd.komelia.ui.book.BooksFilterState
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.bulk.BookBulkActions
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.ui.library.inLibraries
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

class SeriesBooksState(
    private val series: StateFlow<KomeliaSeries?>,
    private val settingsRepository: CommonSettingsRepository,
    private val notifications: AppNotifications,
    private val bookApi: KomgaBookApi,
    private val events: SharedFlow<KomgaEvent>,
    private val taskEmitter: OfflineTaskEmitter?,
    private val screenModelScope: CoroutineScope,
    val cardWidth: StateFlow<Dp>,
    referentialApi: KomgaReferentialApi,
    /** Non-null: lists the books of these libraries (empty: all libraries) instead of [series]'s. */
    private val libraries: StateFlow<List<KomgaLibraryId>>? = null,
    /** Browse > Books: the A-Z strip's letters while sorted by number (books grouped by series name). */
    private val seriesApi: KomgaSeriesApi? = null,
) {
    data class BooksData(
        val books: List<KomeliaBook> = emptyList(),
        val pageSize: Int = 20,
        val totalPages: Int = 1,
        /** Books matching the filter across all pages; shown as the counter in Browse > Books. */
        val totalBooks: Int = 0,
        val currentPage: Int = 1,
        val layout: BooksLayout = BooksLayout.GRID,
        val selectionMode: Boolean = false,
        val selectedBooks: List<KomeliaBook> = emptyList(),
    )

    private val mutableState = MutableStateFlow<LoadState<BooksData>>(LoadState.Uninitialized)
    val state = mutableState.asStateFlow()


    val filterState = BooksFilterState(
        series = this.series,
        referentialApi = referentialApi,
        appNotifications = notifications,
        libraries = libraries,
    )

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, DROP_OLDEST)
    private val reloadMutex = Mutex()

    suspend fun initialize() {
        if (state.value != LoadState.Uninitialized) return

        filterState.initialize()
        // Browse > Books with the A-Z strip on: number and title orders only; others move to Title A-Z
        if (libraries != null) {
            fun keepStripSort(strip: Boolean) {
                if (strip && filterState.state.value.sortOrder !in BooksSort.STRIP)
                    filterState.onSortOrderChange(BooksSort.TITLE_ASC)
            }
            keepStripSort(settingsRepository.getAlphabetStrip().first())
            settingsRepository.getAlphabetStrip().drop(1).onEach { keepStripSort(it) }.launchIn(screenModelScope)
        }
        loadBookData(1)

        screenModelScope.launch { startKomgaEventListener() }
        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            // fork (23 Dec): all that was loaded: only the last part was, and the list jumped there
            if (state.value is LoadState.Success) loadShownAgain()
            delay(1000)
        }.launchIn(screenModelScope)

        filterState.state.drop(1)
            .onEach { loadBookData(1) }
            .launchIn(screenModelScope)

        // Browse > Books: switching between endless scrolling and page numbers starts over from page 1
        if (libraries != null) settingsRepository.getEndlessScroll().drop(1)
            .onEach { loadBookData(1) }
            .launchIn(screenModelScope)
    }

    suspend fun reload() {
        lettersFor = null // counted again too
        loadShownAgain()
    }

    private suspend fun loadShownAgain() {
        when (val currentState = state.value) {
            // Browse > Books scrolling endlessly: reload everything loaded so far in one go
            is LoadState.Success<BooksData> ->
                if (libraries != null && endlessScroll.value) loadBookData(1, refreshLoaded = true)
                else loadBookData(currentState.value.currentPage)

            else -> loadBookData(1)
        }
    }

    private var loadingMore = false
    private val endlessScroll = settingsRepository.getEndlessScroll()
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)

    /** Browse > Books: appends the next page when the grid nears its end. */
    fun loadMore() {
        val current = (state.value as? LoadState.Success<BooksData>)?.value ?: return
        if (loadingMore || current.currentPage >= current.totalPages) return
        loadingMore = true
        screenModelScope.launch {
            loadBookData(current.currentPage + 1, append = true)
            loadingMore = false
        }
    }

    // fork: split into bookCondition / bookPageRequest / fetchBooks / updatedBooksData (was one long function)
    private suspend fun loadBookData(
        page: Int,
        append: Boolean = false,
        refreshLoaded: Boolean = false,
        /** with [refreshLoaded]: load at least this many from the start (an A-Z jump further down). */
        atLeast: Int = 0,
    ) {
        notifications.runCatchingToNotifications {
            val currentState = state.value
            val pageLoadSize = when (currentState) {
                is LoadState.Success<BooksData> -> currentState.value.pageSize
                else -> {
                    mutableState.value = LoadState.Loading
                    settingsRepository.getBookPageLoadSize().first()
                }
            }

            val filter = this.filterState.state.value
            val condition = bookCondition(filter)
            val loadedCount = (currentState as? LoadState.Success<BooksData>)?.value?.books?.size ?: 0
            val pageRequest = KomgaPageRequest(
                pageIndex = if (refreshLoaded) 0 else page - 1,
                size = if (refreshLoaded) maxOf(pageLoadSize, loadedCount, atLeast) else pageLoadSize,
                sort = bookSort(filter),
            )
            val pageResponse = fetchBooks(filter, condition, pageRequest)
            // fork (23 Dec): searched or filtered meanwhile: these are from before, the others are on their way
            val outdated = filter != filterState.state.value
            if (currentState is LoadState.Success && outdated) return@runCatchingToNotifications
            if (!append && !refreshLoaded) pageResponse.lastPageInstead(page)?.let { return loadBookData(it) }

            // fork (23 Dec): as it is now: what was chosen while the books were loading was forgotten
            val newState = when (val shown = state.value as? LoadState.Success<BooksData> ?: currentState) {
                is LoadState.Success<BooksData> ->
                    updatedBooksData(shown.value, pageResponse, pageLoadSize, append, refreshLoaded)

                else -> BooksData(
                    books = pageResponse.content,
                    pageSize = pageLoadSize,
                    totalPages = pageResponse.totalPages,
                    totalBooks = pageResponse.totalElements,
                    currentPage = pageResponse.number + 1,
                    layout = settingsRepository.getBookListLayout().first(),
                    selectionMode = false,
                    selectedBooks = emptyList()
                )
            }
            mutableState.value = LoadState.Success(newState)
            // fork: counting is a request for each letter, so after a change on the server only when it's more or fewer
            val countedBefore = (currentState as? LoadState.Success<BooksData>)?.value?.totalBooks
            if (libraries != null) refreshLetters(force = countedBefore != pageResponse.totalElements)
        }.onFailure { mutableState.value = LoadState.Error(it) }
    }

    /** The library's books (Browse > Books) or the series' books, narrowed by [filter]. */
    private suspend fun bookCondition(filter: BookFilter): BookConditionBuilder {
        if (libraries != null) {
            return allOfBooks {
                inLibraries(libraries.value)
                filter.addConditionTo(this)
            }
        }
        val series = series.filterNotNull().first()
        return allOfBooks {
            // fork: the library too, so a gone series' downloads are looked up with the right server
            if (series.deleted) inLibraries(listOf(series.libraryId))
            seriesId { isEqualTo(series.id) }
            filter.addConditionTo(this)
        }
    }

    /**
     * Across series (Browse > Books), sorting by number keeps each series together: series title first, then
     * number. One order with both fields (Komga reads ), because the client
     * joins several orders into one broken sort parameter. The other orders (title, dates) are one flat list across
     * series.
     */
    private fun bookSort(filter: BookFilter): KomgaSort {
        if (libraries == null || !filter.sortOrder.groupsBySeries) return filter.sortOrder.komgaSort
        return KomgaSort.KomgaBooksSort(
            filter.sortOrder.komgaSort.orders.map { order ->
                KomgaSort.Order("series,${order.property}", order.direction)
            }
        )
    }

    /**
     * Browse > Books lists only books that can be read here: offline that means downloaded ones, as on series pages
     * (the user, 10 Nov: no greyed covers).
     */
    private suspend fun fetchBooks(
        filter: BookFilter,
        condition: BookConditionBuilder,
        pageRequest: KomgaPageRequest,
    ): Page<KomeliaBook> {
        // fork: a series Komga no longer has (served from the device) lists the books downloaded here
        val goneSeries = libraries == null && series.value?.deleted == true
        if (libraries != null || goneSeries) {
            return bookApi.getDownloadedBookList(
                search = KomgaBookSearch(
                    condition = filter.withExtraConditions(condition.toBookCondition()),
                    fullTextSearch = filter.searchTerm.ifBlank { null },
                ),
                pageRequest = pageRequest,
            )
        }
        return bookApi.getBookList(
            conditionBuilder = condition,
            fullTextSearch = filter.searchTerm.ifBlank { null },
            pageRequest = pageRequest,
        )
    }

    /** [current] with a newly loaded page: added at the end ([append]) or in place of what was there. */
    private fun updatedBooksData(
        current: BooksData,
        pageResponse: Page<KomeliaBook>,
        pageLoadSize: Int,
        append: Boolean,
        refreshLoaded: Boolean,
    ): BooksData {
        val books = if (append) {
            val known = current.books.mapTo(HashSet()) { it.id }
            current.books + pageResponse.content.filter { it.id !in known }
        } else {
            pageResponse.content
        }
        // fork: selection kept across all books shown; it was kept only for the newly loaded page, so with endless
        // scrolling the books selected further up were deselected when the next page came in
        val selectedIds = current.selectedBooks.mapTo(HashSet()) { it.id }
        val selected = books.filter { it.id in selectedIds }
        return current.copy(
            books = books,
            pageSize = pageLoadSize,
            // a refresh asks for everything loaded at once; keep counting in normal pages
            totalPages =
                if (refreshLoaded) pagesFor(pageResponse.totalElements, pageLoadSize)
                else pageResponse.totalPages,
            totalBooks = pageResponse.totalElements,
            currentPage =
                if (refreshLoaded) pagesFor(pageResponse.content.size, pageLoadSize)
                else pageResponse.number + 1,
            // fork (23 Dec): none of those chosen is listed any more (marked as unread under the filter Read): an empty
            // page stayed, for choosing nothing
            selectionMode = current.selectionMode && (selected.isNotEmpty() || selectedIds.isEmpty()),
            selectedBooks = selected,
        )
    }

    /** How many pages of [pageSize] [count] books fill (at least one). */
    private fun pagesFor(count: Int, pageSize: Int) = ((count + pageSize - 1) / pageSize).coerceAtLeast(1)

    // ---------------------------------------------------------------- fork: A-Z strip (Browse > Books)

    /**
     * The A-Z strip: each letter ('#' for anything else) in list order, with the index of its first book in the
     * current list, or null when no book starts with it. Sorted by title: the books' first letters; sorted by number
     * (books grouped by series): their series' first letters. Empty for other orders; null until
     * they are counted for the first time.
     */
    val letters = MutableStateFlow<List<Pair<Char, Int?>>?>(null)

    /** The number order's letter for each series (its sort title's first letter), for "Split by letter". */
    val seriesLetters = MutableStateFlow<Map<KomgaSeriesId, Char>>(emptyMap())
    private var lettersJob: Job? = null
    private var lettersFor: Any? = null

    /** Counts the books per first letter (title or series), with the same library, filters and search. */
    private fun refreshLetters(force: Boolean = false) {
        val filter = filterState.state.value
        val key = libraries?.value to filter
        if (!force && key == lettersFor) return
        lettersFor = key
        lettersJob?.cancel()
        val sort = filter.sortOrder
        val bySeries = sort in listOf(BooksSort.NUMBER_ASC, BooksSort.NUMBER_DESC) && seriesApi != null
        if (!bySeries && sort !in listOf(BooksSort.TITLE_ASC, BooksSort.TITLE_DESC)) {
            letters.value = emptyList()
            return
        }
        lettersJob = screenModelScope.launch {
            runCatching {
                val entries = if (bySeries) countsBySeries(filter) else countsByTitle(filter)
                val ascending = sort == BooksSort.TITLE_ASC || sort == BooksSort.NUMBER_ASC
                var offset = 0
                letters.value = (if (ascending) entries else entries.reversed()).map { (letter, n) ->
                    (letter to offset.takeIf { n > 0 }).also { offset += n }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                // no strip rather than one that stays grey; counted again with the next load
                if (letters.value == null) letters.value = emptyList()
                lettersFor = null
            }
        }
    }

    /** Books matching the list (the same downloaded-books search, so offline counts only what's listed) and [extra]. */
    private suspend fun countBooks(filter: BookFilter, extra: BookConditionBuilder.() -> Unit = {}) =
        bookApi.getDownloadedBookList(
            search = KomgaBookSearch(
                condition = filter.withExtraConditions(
                    allOfBooks {
                        inLibraries(libraries?.value.orEmpty())
                        filter.addConditionTo(this)
                        extra()
                    }.toBookCondition()
                ),
                fullTextSearch = filter.searchTerm.ifBlank { null },
            ),
            pageRequest = KomgaPageRequest(size = 1),
        ).totalElements

    /** '#' (digits and signs sort before letters), then A-Z, each with its number of books by title. */
    private suspend fun countsByTitle(filter: BookFilter): List<Pair<Char, Int>> {
        val alphabet = ('A'..'Z').toList()
        val counts = coroutineScope {
            alphabet.map { letter -> async { countBooks(filter) { title { beginsWith(letter.toString()) } } } }
                .awaitAll()
        }
        val other = (countBooks(filter) - counts.sum()).coerceAtLeast(0)
        return listOf('#' to other) + alphabet.zip(counts)
    }

    /**
     * The number order sorts by the series' sort title: groups the library's series by its first letter ('#' for
     * anything else), then counts each group's books with the list's filters.
     */
    private suspend fun countsBySeries(filter: BookFilter): List<Pair<Char, Int>> {
        val series = requireNotNull(seriesApi).getSeriesList(
            conditionBuilder = allOfSeries { inLibraries(libraries?.value.orEmpty()) },
            fulltextSearch = null,
            pageRequest = KomgaPageRequest(unpaged = true),
        ).content
        val groups = series.groupBy { s -> letterOf(s.metadata.titleSort) }
        seriesLetters.value = series.associate { it.id to letterOf(it.metadata.titleSort) }
        val keys = listOf('#') + ('A'..'Z')
        val counts = coroutineScope {
            keys.map { key ->
                async {
                    val ids = groups[key].orEmpty().map { it.id }
                    if (ids.isEmpty()) 0
                    else countBooks(filter) { anyOf { ids.forEach { id -> seriesId { isEqualTo(id) } } } }
                }
            }.awaitAll()
        }
        return keys.zip(counts)
    }

    /**
     * Brings the book at [index] of the whole list into the loaded ones and returns where it is among them:
     * scrolling endlessly, everything up to it is loaded in one request; with page numbers, its page is opened.
     */
    suspend fun loadUpTo(index: Int): Int {
        val current = (state.value as? LoadState.Success<BooksData>)?.value
        val size = current?.pageSize ?: 1
        return when {
            current == null -> 0
            !endlessScroll.value -> {
                val page = index / size + 1
                if (page != current.currentPage) loadBookData(page)
                index % size
            }

            else -> {
                if (index >= current.books.size) loadBookData(1, refreshLoaded = true, atLeast = index + size)
                val loaded = (state.value as? LoadState.Success<BooksData>)?.value?.books?.size ?: 0
                index.coerceAtMost((loaded - 1).coerceAtLeast(0))
            }
        }
    }

    fun onBookPageSizeChange(pageSize: Int) {
        updateCurrentState { it.copy(pageSize = pageSize) }
        screenModelScope.launch {
            settingsRepository.putBookPageLoadSize(pageSize)
            loadBookData(1)
        }
    }

    fun onPageChange(page: Int) {
        screenModelScope.launch {
            setSelectionMode(false)
            loadBookData(page)
        }
    }

    fun bookMenuActions() = BookMenuActions(bookApi, notifications, screenModelScope, taskEmitter)
    fun bookBulkMenuActions() = BookBulkActions(
        markAsRead = { books ->
            launchWithReloadLock {
                books.forEach {
                    bookApi.markReadProgress(it.id, KomgaBookReadProgressUpdateRequest(completed = true))
                }
            }
        },
        markAsUnread = { books -> launchWithReloadLock { books.forEach { bookApi.deleteReadProgress(it.id) } } },
        delete = { books -> launchWithReloadLock { books.forEach { bookApi.deleteBook(it.id) } } },
        download =
            { books -> launchWithReloadLock { books.forEach { requireNotNull(taskEmitter).downloadBook(it.id) } } },
        deleteDownloaded = { books -> launchWithReloadLock { books.forEach { taskEmitter?.deleteBook(it.id) } } }
    )

    private suspend fun launchWithReloadLock(block: suspend () -> Unit) {
        notifications.runCatchingToNotifications {
            reloadMutex.withLock {
                block()
            }
        }
    }

    fun onBookLayoutChange(layout: BooksLayout) {
        updateCurrentState { it.copy(layout = layout) }
        screenModelScope.launch { settingsRepository.putBookListLayout(layout) }
    }

    fun setSelectionMode(editMode: Boolean) {
        updateCurrentState {
            it.copy(
                selectionMode = editMode,
                selectedBooks = if (!editMode) emptyList() else it.selectedBooks
            )
        }
    }

    fun onBookSelect(book: KomeliaBook) {
        val currState = state.value
        if (currState !is LoadState.Success<BooksData>) return
        val currentlySelected = currState.value.selectedBooks

        if (currentlySelected.any { it.id == book.id }) {
            val selection = currentlySelected.filter { it.id != book.id }
            updateCurrentState { state ->
                state.copy(
                    selectedBooks = currentlySelected.filter { it.id != book.id },
                    selectionMode = selection.isNotEmpty()
                )
            }
        } else updateCurrentState { state ->
            state.copy(
                selectedBooks = state.selectedBooks + book,
                selectionMode = true
            )
        }
    }

    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
    }

    fun startKomgaEventHandler() {
        reloadEventsEnabled.value = true
    }

    private suspend fun startKomgaEventListener() {
        events.collect { event ->
            when (event) {
                is KomgaEvent.BookEvent -> onBookChanged(event.seriesId)
                // fork (24 Dec): the scan of a folder on this device tells of new books with their series only
                is KomgaEvent.SeriesEvent -> onBookChanged(event.seriesId)
                is KomgaEvent.ReadProgressEvent -> onBookReadProgressChanged(event.bookId)
                else -> {}
            }
        }
    }

    private suspend fun onBookChanged(eventSeriesId: KomgaSeriesId) {
        if (libraries != null || eventSeriesId == series.value?.id) {
            reloadMutex.withLock { reloadJobsFlow.tryEmit(Unit) }
        }
    }

    private suspend fun onBookReadProgressChanged(eventBookId: KomgaBookId) {
        val currentState = state.value
        if (currentState !is LoadState.Success<BooksData>) return

        if (currentState.value.books.any { it.id == eventBookId }) {
            reloadMutex.withLock { reloadJobsFlow.tryEmit(Unit) }
        }
    }

    private fun updateCurrentState(transform: (settings: BooksData) -> BooksData) {
        mutableState.update {
            when (it) {
                is LoadState.Success<BooksData> -> LoadState.Success(transform(it.value))
                else -> it
            }
        }
    }


}