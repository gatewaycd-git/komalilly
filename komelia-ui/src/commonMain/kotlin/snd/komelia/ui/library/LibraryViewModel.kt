// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import kotlinx.coroutines.CancellationException
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.ui.library.LibraryTab.BOOKS
import snd.komelia.ui.series.SeriesBooksState

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.library.LibraryTab.COLLECTIONS
import snd.komelia.ui.library.LibraryTab.READ_LISTS
import snd.komelia.ui.library.LibraryTab.SERIES
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.CollectionAdded
import snd.komga.client.sse.KomgaEvent.CollectionDeleted
import snd.komga.client.sse.KomgaEvent.ReadListAdded
import snd.komga.client.sse.KomgaEvent.ReadListDeleted

class LibraryViewModel(
    private val libraryApi: KomgaLibraryApi,
    private val collectionApi: KomgaCollectionsApi,
    private val readListsApi: KomgaReadListApi,
    private val taskEmitter: OfflineTaskEmitter?,
    seriesApi: KomgaSeriesApi,
    bookApi: KomgaBookApi,
    referentialApi: KomgaReferentialApi,

    private val appNotifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    libraryFlow: Flow<KomgaLibrary?>,
    /** fork: the libraries this page lists (empty: all of them) */
    val libraries: StateFlow<List<KomgaLibraryId>>,
    private val settingsRepository: CommonSettingsRepository,
    /** fork: pull-to-refresh also brings the device's copy of the Komga library up to date */
    private val refreshKomgaCopy: () -> Unit = {},
    /** fork: scans the page's local libraries, so new folders show after a pull */
    private val rescanLocal: suspend () -> Unit = {},
    /**
     * fork: which libraries and books lists leave out (libraries switched off, unavailable books); a change made in
     * Settings reloads this screen even when it wasn't on screen to hear the reload then
     */
    private val listScope: Flow<Any> = emptyFlow(),
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {
    val library = libraryFlow.stateIn(screenModelScope, SharingStarted.Eagerly, null)
    val cardWidth = settingsRepository.getCardWidth().map { Dp(it.toFloat()) }
        .stateIn(screenModelScope, SharingStarted.Eagerly, DEFAULT_CARD_WIDTH.dp)

    /** fork: "Split by letter" on Browse > Series and Books (each remembered). */
    val splitSeries = settingsRepository.getSplitSeriesByLetter()
        .stateIn(screenModelScope, SharingStarted.Eagerly, false)
    fun setSplitSeries(split: Boolean) = screenModelScope.launch { settingsRepository.putSplitSeriesByLetter(split) }
    val splitBooks = settingsRepository.getSplitBooksByLetter().stateIn(screenModelScope, SharingStarted.Eagerly, false)
    fun setSplitBooks(split: Boolean) = screenModelScope.launch { settingsRepository.putSplitBooksByLetter(split) }

    var currentTab by mutableStateOf(SERIES)
    var collectionsCount by mutableIntStateOf(0)
        private set
    var readListsCount by mutableIntStateOf(0)
        private set

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, DROP_OLDEST)

    /**
     * fork: the libraries this page is narrowed to (a server's, a folder's or this device's, from a pill on a series or
     * book page): Series and Books get it as a filter chip, Collections and Read lists list only theirs. Empty: all.
     */
    val libraryGroup = MutableStateFlow<List<KomgaLibraryId>>(emptyList())
    /** fork: the group's name, on its chip ("Cornflower", "Magnolia", "This device") */
    var libraryGroupName by mutableStateOf("")
        private set

    val seriesTabState = LibrarySeriesTabState(
        seriesApi = seriesApi,
        referentialApi = referentialApi,
        notifications = appNotifications,
        komgaEvents = komgaEvents,
        settingsRepository = settingsRepository,
        libraries = libraries,
        cardWidth = cardWidth,
        taskEmitter = taskEmitter,
    )
    /** Books tab: the books of the library (or all libraries), reusing the series page's book list. */
    val booksTabState = SeriesBooksState(
        series = MutableStateFlow(null),
        settingsRepository = settingsRepository,
        notifications = appNotifications,
        bookApi = bookApi,
        events = komgaEvents,
        taskEmitter = taskEmitter,
        screenModelScope = screenModelScope,
        cardWidth = cardWidth,
        referentialApi = referentialApi,
        libraries = libraries,
        seriesApi = seriesApi,
    )
    val collectionsTabState = LibraryCollectionsTabState(
        collectionApi = collectionApi,
        appNotifications = appNotifications,
        events = komgaEvents,
        libraries = libraries,
        cardWidth = cardWidth,
        libraryGroup = libraryGroup,
    )
    val readListsTabState = LibraryReadListsTabState(
        readListApi = readListsApi,
        appNotifications = appNotifications,
        komgaEvents = komgaEvents,
        libraries = libraries,
        cardWidth = cardWidth,
        libraryGroup = libraryGroup,
    )
    val showToolbar = seriesTabState.isInEditMode.map { !it }
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)

    /** fork: the libraries chip removed on any tab: the whole page goes back to all libraries. */
    fun clearLibraryGroup() {
        if (libraryGroup.value.isEmpty()) return
        libraryGroup.value = emptyList()
        libraryGroupName = ""
        seriesTabState.filterState.update { it.copy(libraries = emptyList(), librariesName = "") }
        booksTabState.filterState.update { it.copy(libraries = emptyList(), librariesName = "") }
        // Series and Books reload by themselves when their filter changes; these two were listed for the group
        if (collectionsTabState.state.value !is Uninitialized) collectionsTabState.reload()
        if (readListsTabState.state.value !is Uninitialized) readListsTabState.reload()
        screenModelScope.launch { loadItemCounts() }
    }

    /** fork: "Clear all" and the filters sheet's Reset, on Series: the libraries chip goes for every tab. */
    fun clearSeriesFilters() {
        seriesTabState.filterState.clearFilters()
        clearLibraryGroup()
    }

    /** fork: as [clearSeriesFilters], on Books. */
    fun clearBooksFilters() {
        booksTabState.filterState.clearFilters()
        clearLibraryGroup()
    }

    /** [tab]: the one asked for (see [openTab]), in place of the last chosen one. */
    fun initialize(seriesFilter: SeriesScreenFilter? = null, tab: LibraryTab? = null) {
        if (state.value !is Uninitialized) return
        // fork: a pill's group of libraries narrows every tab of this page
        val group = seriesFilter?.libraries.orEmpty()
        if (group.isNotEmpty()) {
            libraryGroup.value = group
            val name = seriesFilter?.librariesName.orEmpty()
            libraryGroupName = name
            booksTabState.filterState.update { it.copy(libraries = group, librariesName = name) }
        }

        // Browse reopens on the last chosen Series | Books tab; a series filter (e.g. a genre link) shows series
        if (seriesFilter != null) currentTab = SERIES
        else if (tab == null) screenModelScope.launch {
            if (settingsRepository.getBrowseShowsBooks().first()) currentTab = BOOKS
        }

        screenModelScope.launch { loadItemCounts() }
        startKomgaEventListener()
        listScope.distinctUntilChanged().drop(1).onEach { reload() }.launchIn(screenModelScope)

        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            loadItemCounts()
            delay(1000)
        }.launchIn(screenModelScope)
    }

    /** fork: pull-to-refresh: reload, and catch the device's copy of the Komga library up in the background */
    fun pullToRefresh() {
        refreshKomgaCopy()
        mutableState.value = Loading
        screenModelScope.launch {
            // a folder that can't be read is marked by the scan itself; the list is reloaded all the same
            runCatching { rescanLocal() }.onFailure { if (it is CancellationException) throw it }
            reload()
        }
    }

    fun reload() {
        mutableState.value = Loading
        screenModelScope.launch {
            loadItemCounts()
            when (currentTab) {
                SERIES -> seriesTabState.reload()
                BOOKS -> booksTabState.reload()
                COLLECTIONS -> collectionsTabState.reload()
                READ_LISTS -> readListsTabState.reload()
            }
        }
    }

    private suspend fun loadItemCounts() {
        if (state.value is Error) return

        appNotifications.runCatchingToNotifications {
            mutableState.value = Loading
            val pageRequest = KomgaPageRequest(size = 0)
            val libraryIds = libraryGroup.value.ifEmpty { libraries.value }
            collectionsCount = collectionApi.getAll(libraryIds = libraryIds, pageRequest = pageRequest).totalElements
            readListsCount = readListsApi.getAll(libraryIds = libraryIds, pageRequest = pageRequest).totalElements

            if (collectionsCount == 0 && currentTab == COLLECTIONS) currentTab = SERIES
            if (readListsCount == 0 && currentTab == READ_LISTS) currentTab = SERIES
            mutableState.value = Success(Unit)
        }.onFailure { mutableState.value = Error(it) }
    }

    /** From outside the page, which can be in the middle of selecting: that ends. */
    fun openTab(tab: LibraryTab) {
        if (tab != currentTab) {
            seriesTabState.onEditModeChange(false)
            booksTabState.setSelectionMode(false)
        }
        when (tab) {
            SERIES -> toBrowseTab()
            BOOKS -> toBooksTab()
            COLLECTIONS -> toCollectionsTab()
            READ_LISTS -> toReadListsTab()
        }
    }

    fun toBrowseTab() {
        currentTab = SERIES
        screenModelScope.launch { settingsRepository.putBrowseShowsBooks(false) }
    }

    fun toBooksTab() {
        currentTab = BOOKS
        screenModelScope.launch { settingsRepository.putBrowseShowsBooks(true) }
    }

    fun toCollectionsTab() {
        currentTab = COLLECTIONS
    }

    fun toReadListsTab() {
        currentTab = READ_LISTS
    }

    fun libraryActions() = LibraryMenuActions(libraryApi, appNotifications, taskEmitter, screenModelScope)

    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
    }

    fun startKomgaEventHandler() {
        reloadEventsEnabled.value = true

    }

    private fun startKomgaEventListener() {
        komgaEvents.onEach { event ->
            when (event) {
                is ReadListAdded, is ReadListDeleted -> reloadJobsFlow.tryEmit(Unit)
                is CollectionAdded, is CollectionDeleted -> reloadJobsFlow.tryEmit(Unit)

                else -> {}
            }
        }.launchIn(screenModelScope)
    }
}

enum class LibraryTab {
    SERIES,
    BOOKS,
    COLLECTIONS,
    READ_LISTS
}

