// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.common.lastPageInstead
import snd.komga.client.search.SeriesConditionBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.series.SeriesFilter
import snd.komelia.ui.series.SeriesFilterState
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort.KomgaSeriesSort
import snd.komga.client.common.Page
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesSearch
import snd.komelia.ui.common.itemlist.letterOf
import snd.komga.client.sse.KomgaEvent

class LibrarySeriesTabState(
    private val seriesApi: KomgaSeriesApi,
    referentialApi: KomgaReferentialApi,
    private val notifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    private val settingsRepository: CommonSettingsRepository,
    /** fork: the libraries listed (empty: all) */
    private val libraries: StateFlow<List<KomgaLibraryId>>,
    private val taskEmitter: OfflineTaskEmitter?,
    val cardWidth: StateFlow<Dp>,
) : StateScreenModel<LoadState<Unit>>(LoadState.Uninitialized) {
    val pageLoadSize = MutableStateFlow(50)
    var series by mutableStateOf<List<KomeliaSeries>>(emptyList())
        private set
    var totalSeriesPages by mutableIntStateOf(1)
        private set
    var totalSeriesCount by mutableIntStateOf(0)
        private set
    var currentSeriesPage by mutableIntStateOf(1)
        private set

    val isInEditMode = MutableStateFlow(false)
    var selectedSeries by mutableStateOf<List<KomeliaSeries>>(emptyList())
        private set

    val filterState: SeriesFilterState = SeriesFilterState(
        defaultSort = SeriesSort.TITLE_ASC,
        libraries = libraries,
        referentialApi = referentialApi,
        appNotifications = notifications,
    )

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, BufferOverflow.DROP_OLDEST)

    fun initialize(filter: SeriesScreenFilter? = null) {
        if (state.value !is LoadState.Uninitialized) return

        screenModelScope.launch {
            filterState.initialize()
            if (filter != null) filterState.applyFilter(filter)
            // with the A-Z strip on, Browse sorts by title only; switching it on moves other orders to Title A-Z
            fun keepStripSort(strip: Boolean) {
                if (strip && filterState.state.value.sortOrder !in SeriesSort.STRIP)
                    filterState.onSortOrderChange(SeriesSort.TITLE_ASC)
            }
            keepStripSort(settingsRepository.getAlphabetStrip().first())
            settingsRepository.getAlphabetStrip().drop(1).onEach { keepStripSort(it) }.launchIn(screenModelScope)

            pageLoadSize.value = settingsRepository.getSeriesPageLoadSize().first()
            loadSeriesPage(1)

            settingsRepository.getSeriesPageLoadSize()
                .onEach {
                    if (pageLoadSize.value != it) {
                        pageLoadSize.value = it
                        loadSeriesPage(1)
                    }
                }.launchIn(screenModelScope)
        }
        startKomgaEventListener()

        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            // endless: refresh everything loaded so far; page numbers: reload the page on screen
            if (endlessScroll.value) refreshLoaded() else loadSeriesPage(currentSeriesPage)
            delay(1000)
        }.launchIn(screenModelScope)

        settingsRepository.getEndlessScroll().drop(1)
            .onEach { loadSeriesPage(1) }
            .launchIn(screenModelScope)

        filterState.state.drop(1).onEach { loadSeriesPage(1) }
            .launchIn(screenModelScope)
    }

    fun reload() {
        lettersFor = null
        screenModelScope.launch {
            loadSeriesPage(1)
        }
    }

    fun seriesMenuActions() = SeriesMenuActions(seriesApi, notifications, taskEmitter, screenModelScope)

    fun onPageSizeChange(pageSize: Int) {
        pageLoadSize.value = pageSize
        screenModelScope.launch { settingsRepository.putSeriesPageLoadSize(pageSize) }
        notifications.runCatchingToNotifications(screenModelScope) {
            loadSeriesPage(1)
        }
    }

    private var loadingMore = false
    private val endlessScroll = settingsRepository.getEndlessScroll()
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)

    /** Browse scrolls endlessly: appends the next page when the grid nears its end. */
    fun loadMore() {
        if (loadingMore || currentSeriesPage >= totalSeriesPages || state.value !is LoadState.Success) return
        loadingMore = true
        screenModelScope.launch {
            notifications.runCatchingToNotifications {
                val filter = filterState.state.value
                val next = getAllSeries(currentSeriesPage + 1, filter)
                // fork (23 Dec): searched or filtered meanwhile: this is the next part of the list from before
                if (filter != filterState.state.value) return@runCatchingToNotifications
                val known = series.mapTo(HashSet()) { it.id }
                series = series + next.content.filter { it.id !in known }
                currentSeriesPage = next.number + 1
                totalSeriesPages = next.totalPages
                totalSeriesCount = next.totalElements
            }
            loadingMore = false
        }
    }

    /** Server changes: reload everything loaded so far in one request, keeping the scroll position. */
    private suspend fun refreshLoaded() {
        lettersFor = null // the counts may have changed too
        val loaded = series.size
        if (loaded <= pageLoadSize.value) return loadSeriesPage(1)
        notifications.runCatchingToNotifications {
            val filter = filterState.state.value
            val condition = allOfSeries {
                inLibraries(libraries.value)
                filter.addConditionTo(this)
            }
            val all = seriesApi.getSeriesList(
                conditionBuilder = condition,
                fulltextSearch = filter.searchTerm.ifBlank { null },
                pageRequest = KomgaPageRequest(size = loaded, pageIndex = 0, sort = filter.sortOrder.komgaSort)
            )
            // fork (23 Dec): searched or filtered meanwhile: these are from before
            if (filter != filterState.state.value) return@runCatchingToNotifications
            show(all.content)
            totalSeriesCount = all.totalElements
            refreshLetters(force = true)
        }
    }

    /** fork (23 Dec): of what is chosen, only what is listed stays: an action would be done unseen to the others. */
    private fun show(listed: List<KomeliaSeries>) {
        series = listed
        if (selectedSeries.isEmpty()) return
        val ids = selectedSeries.mapTo(HashSet()) { it.id }
        selectedSeries = listed.filter { it.id in ids }
        if (selectedSeries.isEmpty()) onEditModeChange(false)
    }

    fun onPageChange(pageNumber: Int) {
        onEditModeChange(false)
        screenModelScope.launch { loadSeriesPage(pageNumber) }
    }

    fun onEditModeChange(editMode: Boolean) {
        this.isInEditMode.value = editMode
        if (!editMode) {
            selectedSeries = emptyList()
        }

    }

    fun onSeriesSelect(series: KomeliaSeries) {
        if (selectedSeries.any { it.id == series.id }) {
            selectedSeries = selectedSeries.filter { it.id != series.id }
        } else this.selectedSeries += series

        if (selectedSeries.isNotEmpty() && !isInEditMode.value) onEditModeChange(true)
    }

    // ---------------------------------------------------------------- fork: A-Z strip

    /**
     * The A-Z strip: each letter ('#' for anything else) in list order, with the index of its first series in the
     * current list, or null when no series starts with it. Empty unless the list is sorted by title;
     * null until they are counted for the first time.
     */
    val letters = MutableStateFlow<List<Pair<Char, Int?>>?>(null)
    private var lettersJob: Job? = null
    private var lettersFor: Any? = null

    /** Counts the series per first letter of their sort title, with the same library, filters and search. */
    private fun refreshLetters(force: Boolean = false) {
        val filter = filterState.state.value
        val key = libraries.value to filter
        if (!force && key == lettersFor) return
        lettersFor = key
        lettersJob?.cancel()
        val sort = filter.sortOrder
        if (sort != SeriesSort.TITLE_ASC && sort != SeriesSort.TITLE_DESC) {
            letters.value = emptyList()
            return
        }
        lettersJob = screenModelScope.launch {
            runCatching {
                val counts = countsAtOnce(filter) ?: countsOneByOne(filter)
                // digits and signs sort before letters
                val entries = (listOf('#') + ('A'..'Z')).map { it to (counts[it] ?: 0) }
                var offset = 0
                letters.value = (if (sort == SeriesSort.TITLE_ASC) entries else entries.reversed()).map { (letter, n) ->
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

    private fun conditionFor(filter: SeriesFilter, extra: SeriesConditionBuilder.() -> Unit = {}) = allOfSeries {
        inLibraries(libraries.value)
        filter.addConditionTo(this)
        extra()
    }

    private suspend fun countsAtOnce(filter: SeriesFilter): Map<Char, Int>? =
        seriesApi.getFirstCharacterCounts(
            KomgaSeriesSearch(conditionFor(filter).toSeriesCondition(), filter.searchTerm.ifBlank { null })
        )?.let { byLetter(it) }

    /** For lists that can't be asked for all letters in one request (what's on the device, an older Komga). */
    private suspend fun countsOneByOne(filter: SeriesFilter): Map<Char, Int> = coroutineScope {
        suspend fun count(extra: SeriesConditionBuilder.() -> Unit = {}) = seriesApi.getSeriesList(
            conditionBuilder = conditionFor(filter, extra),
            fulltextSearch = filter.searchTerm.ifBlank { null },
            pageRequest = KomgaPageRequest(size = 1),
        ).totalElements

        val letters = ('A'..'Z').toList()
        val counts = letters
            .map { letter -> async { count { titleSort { beginsWith(letter.toString()) } } } }
            .awaitAll()
        val other = (count() - counts.sum()).coerceAtLeast(0)
        letters.zip(counts).toMap() + ('#' to other)
    }

    /**
     * Brings the series at [index] of the whole list into the loaded ones and returns where it is among them:
     * scrolling endlessly, everything up to it is loaded in one request; with page numbers, its page is opened.
     */
    suspend fun loadUpTo(index: Int): Int {
        val size = pageLoadSize.value
        if (!endlessScroll.value) {
            val page = index / size + 1
            if (page != currentSeriesPage) loadSeriesPage(page)
            return index % size
        }
        if (index >= series.size) loadAllUpTo(index, size)
        return index.coerceAtMost(series.lastIndex.coerceAtLeast(0))
    }

    private suspend fun loadAllUpTo(index: Int, size: Int) {
        notifications.runCatchingToNotifications {
            val filter = filterState.state.value
            val all = seriesApi.getSeriesList(
                conditionBuilder = allOfSeries {
                    inLibraries(libraries.value)
                    filter.addConditionTo(this)
                },
                fulltextSearch = filter.searchTerm.ifBlank { null },
                pageRequest = KomgaPageRequest(size = index + size, pageIndex = 0, sort = filter.sortOrder.komgaSort)
            )
            // fork (23 Dec): searched or filtered meanwhile: these are from before
            if (filter != filterState.state.value) return@runCatchingToNotifications
            show(all.content)
            totalSeriesCount = all.totalElements
            // the next page asked for overlaps what's loaded rather than leaving a gap
            currentSeriesPage = series.size / size
            totalSeriesPages = (all.totalElements + size - 1) / size
        }
    }

    private suspend fun loadSeriesPage(page: Int) {
        notifications.runCatchingToNotifications {
            val loadStateDelay = delayLoadState()
            currentSeriesPage = page
            val filter = filterState.state.value
            val seriesPage = getAllSeries(page, filter)

            loadStateDelay.cancel()
            // fork (23 Dec): as above; the list for what is asked now comes after this one
            if (filter != filterState.state.value) return@runCatchingToNotifications
            seriesPage.lastPageInstead(page)?.let { return loadSeriesPage(it) }

            currentSeriesPage = seriesPage.number + 1
            totalSeriesPages = seriesPage.totalPages
            totalSeriesCount = seriesPage.totalElements
            show(seriesPage.content)
            mutableState.value = LoadState.Success(Unit)
            refreshLetters()
        }.onFailure { mutableState.value = LoadState.Error(it) }
    }

    private suspend fun getAllSeries(
        page: Int,
        filter: SeriesFilter
    ): Page<KomeliaSeries> {
        val condition = allOfSeries {
            inLibraries(libraries.value)
            filter.addConditionTo(this)
        }

        return seriesApi.getSeriesList(
            conditionBuilder = condition,
            fulltextSearch = filter.searchTerm.ifBlank { null },
            pageRequest = KomgaPageRequest(
                size = pageLoadSize.value,
                pageIndex = page - 1,
                sort = filter.sortOrder.komgaSort
            )
        )
    }

    private fun delayLoadState(): Deferred<Unit> {
        return screenModelScope.async {
            delay(200)
            if (state.value !is LoadState.Error) mutableState.value = LoadState.Loading
        }
    }


    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
    }

    fun startKomgaEventHandler() {
        reloadEventsEnabled.value = true
    }

    private fun startKomgaEventListener() {
        komgaEvents.onEach { event ->
            when (event) {
                is KomgaEvent.SeriesChanged -> onSeriesChange(event)
                is KomgaEvent.SeriesAdded -> onSeriesChange(event)
                is KomgaEvent.SeriesDeleted -> onSeriesChange(event)
                is KomgaEvent.ReadProgressSeriesChanged -> onReadProgressChange(event)
                is KomgaEvent.ReadProgressSeriesDeleted -> onReadProgressChange(event)
                else -> {}
            }
        }.launchIn(screenModelScope)
    }

    private fun onSeriesChange(event: KomgaEvent.SeriesEvent) {
        if (libraries.value.isEmpty() || event.libraryId in libraries.value) {
            reloadJobsFlow.tryEmit(Unit)
        }
    }

    private fun onReadProgressChange(event: KomgaEvent.ReadProgressSeriesEvent) {
        if (series.any { it.id == event.seriesId }) {
            reloadJobsFlow.tryEmit(Unit)
        }
    }


    enum class SeriesSort(val komgaSort: KomgaSeriesSort) {
        UPDATED_DESC(KomgaSeriesSort.byLastModifiedDateDesc()),
        UPDATED_ASC(KomgaSeriesSort.byLastModifiedDateAsc()),
        RELEASE_DATE_DESC(KomgaSeriesSort.byReleaseDateDesc()),
        RELEASE_DATE_ASC(KomgaSeriesSort.byReleaseDateAsc()),
        TITLE_ASC(KomgaSeriesSort.byTitleAsc()),
        TITLE_DESC(KomgaSeriesSort.byTitleDesc()),
        DATE_ADDED_DESC(KomgaSeriesSort.byCreatedDateDesc()),
        DATE_ADDED_ASC(KomgaSeriesSort.byCreatedDateAsc()),
        //        FOLDER_NAME_ASC(KomgaSeriesSort.byFolderNameAsc()),
//        FOLDER_NAME_DESC(KomgaSeriesSort.byFolderNameDesc()),
//        BOOKS_COUNT_ASC(KomgaSeriesSort.byBooksCountAsc()),
//        BOOKS_COUNT_DESC(KomgaSeriesSort.byBooksCountDesc())
        ;

        companion object {
            /** fork: Browse's orders while the A-Z strip is on (date orders are on Home's shelves). */
            val STRIP = listOf(TITLE_ASC, TITLE_DESC)
        }
    }

}

/** The strip's letters from counts by first character: 'a' and 'A' together, anything else under '#'. */
internal fun byLetter(byCharacter: Map<String, Int>): Map<Char, Int> =
    byCharacter.entries.groupBy({ letterOf(it.key) }, { it.value }).mapValues { (_, counts) -> counts.sum() }
