// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.search

import snd.komelia.settings.CommonSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import androidx.compose.ui.unit.dp
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LoadState
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.series.KomgaSeriesSearch

@OptIn(FlowPreview::class)
class SearchViewModel(
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    private val appNotifications: AppNotifications,
    private val libraries: StateFlow<List<KomgaLibrary>>,
    settingsRepository: CommonSettingsRepository,
) : StateScreenModel<LoadState<Unit>>(LoadState.Uninitialized) {

    /** Results show as a cover grid with the same card size as Browse. */
    val cardWidth = settingsRepository.getCardWidth().map { it.dp }
        .stateIn(screenModelScope, SharingStarted.Eagerly, DEFAULT_CARD_WIDTH.dp)

    var seriesResults by mutableStateOf<List<KomeliaSeries>>(emptyList())
        private set
    var seriesCurrentPage by mutableIntStateOf(1)
        private set
    var seriesTotalPages by mutableIntStateOf(1)
        private set

    var bookResults by mutableStateOf<List<KomeliaBook>>(emptyList())
        private set
    var bookCurrentPage by mutableIntStateOf(1)
        private set
    var bookTotalPages by mutableIntStateOf(1)
        private set

    var query by mutableStateOf("")

    private var queryJob: Job? = null
    private var userSelectedTab by mutableStateOf(SearchResultsTab.SERIES)
    var currentTab by mutableStateOf(SearchResultsTab.SERIES)
        private set

    suspend fun initialize(initialQuery: String?) {
        // already set up: returning to the screen (initialQuery null) keeps the results and scroll position
        if (state.value != LoadState.Uninitialized && (initialQuery == null || initialQuery == query)) return
        mutableState.value = LoadState.Loading
        initialQuery?.let { query = it }
        loadSearchResults()

        queryJob?.cancel() // fork (24 Dec): opened again with another search: one of these is enough
        queryJob = screenModelScope.launch {
            snapshotFlow { query }
                .drop(if (initialQuery != null) 1 else 0)
                .debounce {
                    if (it.isBlank()) 0
                    else 500
                }
                .distinctUntilChanged()
                // fork: typing on replaces a search still running
                .collectLatest { loadSearchResults() }
        }
    }

    fun reload() {
        screenModelScope.launch {
            mutableState.value = LoadState.Loading
            loadSearchResults()
        }
    }

    private suspend fun loadSearchResults() {
        currentTab = userSelectedTab
        // fork: both at once
        val failure = coroutineScope {
            listOf(async { loadSeriesPage(1) }, async { loadBooksPage(1) }).awaitAll().firstNotNullOfOrNull { it }
        }
        showLoaded(failure)
        if (seriesResults.isEmpty() && bookResults.isNotEmpty() && currentTab == SearchResultsTab.SERIES) {
            currentTab = SearchResultsTab.BOOKS
        }
    }

    /**
     * fork (24 Dec): the results, or what kept them from loading. That was replaced with "loaded" at once, so a server
     * in trouble looked like "No results"; and after a search as you typed that failed, the error stayed for good.
     */
    private fun showLoaded(failure: Throwable?) {
        mutableState.value = if (failure == null) LoadState.Success(Unit) else LoadState.Error(failure)
    }

    fun onSeriesPageChange(pageNumber: Int) {
        screenModelScope.launch {
            mutableState.value = LoadState.Loading
            showLoaded(loadSeriesPage(pageNumber))
        }
    }

    /** What kept the page from loading; null when it has. */
    private suspend fun loadSeriesPage(pageNumber: Int): Throwable? {
        val asked = query
        return appNotifications.runCatchingToNotifications {
            val page = seriesApi.getSeriesList(
                KomgaSeriesSearch(fullTextSearch = query),
                KomgaPageRequest(
                    pageIndex = pageNumber - 1,
                    size = 10,
                    sort = if (query.isBlank()) KomgaSort.KomgaSeriesSort.byLastModifiedDateDesc()
                        else KomgaSort.Unsorted
                )
            )

            if (asked != query) return@runCatchingToNotifications // searched for something else meanwhile
            seriesCurrentPage = page.number + 1
            seriesTotalPages = page.totalPages
            seriesResults = page.content
        }.exceptionOrNull()
    }

    fun onBookPageChange(pageNumber: Int) {
        screenModelScope.launch {
            mutableState.value = LoadState.Loading
            showLoaded(loadBooksPage(pageNumber))
        }
    }

    /** What kept the page from loading; null when it has. */
    private suspend fun loadBooksPage(pageNumber: Int): Throwable? {
        val asked = query
        return appNotifications.runCatchingToNotifications {
            val page = bookApi.getBookList(
                KomgaBookSearch(fullTextSearch = query),
                KomgaPageRequest(
                    pageIndex = pageNumber - 1,
                    size = 10,
                    sort = if (query.isBlank()) KomgaSort.KomgaBooksSort.byLastModifiedDateDesc()
                        else KomgaSort.Unsorted
                )
            )

            if (asked != query) return@runCatchingToNotifications // as above
            bookCurrentPage = page.number + 1
            bookTotalPages = page.totalPages
            bookResults = page.content
        }.exceptionOrNull()
    }

    fun onSearchTypeChange(type: SearchResultsTab) {
        this.currentTab = type
        this.userSelectedTab = type
    }

    enum class SearchResultsTab {
        SERIES,
        BOOKS,
    }
}

data class SearchResults(
    val series: List<KomeliaSeries>,
    val books: List<KomeliaBook>
)
