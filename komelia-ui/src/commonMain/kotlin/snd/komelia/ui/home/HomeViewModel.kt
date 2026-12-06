// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.komga.api.model.KomeliaBook
import snd.komga.client.series.KomgaSeriesId
import kotlinx.coroutines.flow.StateFlow
import snd.komga.client.search.allOfBooks
import snd.komga.client.common.KomgaSort
import snd.komga.client.book.KomgaReadStatus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.settled
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilterRepository
import snd.komelia.homefilters.SeriesHomeScreenFilter
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.remembered.RememberedHero
import snd.komelia.remembered.RememberedHome
import snd.komelia.remembered.isFor
import snd.komelia.remembered.RememberedShelf
import snd.komelia.ui.LoadState
import snd.komelia.ui.library.inLibraries
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.series.KomgaSeriesSearch
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.allOfSeries
import snd.komga.client.sse.KomgaEvent.BookEvent
import snd.komga.client.sse.KomgaEvent.ReadProgressEvent
import snd.komga.client.sse.KomgaEvent.ReadProgressSeriesEvent
import snd.komga.client.sse.KomgaEvent.SeriesEvent

private val logger = KotlinLogging.logger("snd.komelia.ui.home.HomeViewModel")

class HomeViewModel(
    /** fork: Home shows these libraries only (empty = all libraries) */
    private val libraries: List<KomgaLibraryId>,
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    private val appNotifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    private val filterRepository: HomeScreenFilterRepository,
    private val taskEmitter: OfflineTaskEmitter?,
    /** fork: downloaded books per series (null where there are no downloads), for On this device */
    private val downloadedSeries: StateFlow<Map<KomgaSeriesId, Int>>?,
    cardWidthFlow: Flow<Dp>,
    /** fork: pull-to-refresh also brings the device's copy of the Komga library up to date */
    private val refreshKomgaCopy: () -> Unit = {},
    /**
     * fork: which libraries and books lists leave out (libraries switched off, unavailable books); a change made in
     * Settings reloads this screen even when it wasn't on screen to hear the reload then
     */
    private val listScope: Flow<Any> = emptyFlow(),
    /**
     * fork: Home as it was shown the last time, to show at once while the server is asked (null: nothing kept, e.g.
     * offline, where Home shows the downloads)
     */
    private val remembered: RememberedHomes? = null,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {
    val cardWidth = cardWidthFlow.stateIn(screenModelScope, Eagerly, DEFAULT_CARD_WIDTH.dp)

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, DROP_OLDEST)

    val currentFilters = MutableStateFlow(emptyList<HomeFilterData>())
    val activeFilterNumber = MutableStateFlow(0)

    /** fork: the book on Home's Continue reading card and the next books of its series */
    val hero = MutableStateFlow<HomeHero?>(null)

    /** fork: the Continue reading card when Home shows only what's on this device */
    val heroLocal = MutableStateFlow<HomeHero?>(null)

    /** fork: Everything (false) or On this device (true) */
    val localOnly = MutableStateFlow(false)

    /** fork: downloaded books not started yet, for On this device */
    val unstartedLocal = MutableStateFlow<List<KomeliaBook>>(emptyList())

    val canShowLocalOnly: Boolean get() = downloadedSeries != null

    /** fork: Home shows what it showed the last time and is asking the server for what's there now */
    val refreshing = MutableStateFlow(false)

    /** fork: every Home filter, hidden ones included, for the Customize sheet */
    val allFilters = filterRepository.getFilters().stateIn(screenModelScope, Eagerly, emptyList())

    /** fork: [initialize] ran (Home may show what was kept before it does) */
    private var initialized = false

    init {
        // fork: what was kept, on Home's very first frame (no empty Home while it is read): its rows as they were
        // shown; initialize() then matches them to Home's rows as they are now
        remembered?.atHand?.invoke()?.let { kept -> showKept(kept, kept.shelves.map { it.filter }) }
    }

    /** fork: the Customize sheet's result: the filters in their new order, some turned off */
    fun saveCustomization(filters: List<HomeScreenFilter>) {
        screenModelScope.launch {
            filterRepository.putFilters(filters.mapIndexed { index, filter -> filter.withOrder(index + 1) })
        }
    }

    suspend fun initialize() {
        if (initialized) return
        initialized = true

        if (showRemembered()) refreshRemembered() else load()
        startKomgaEventListener()
        listScope.distinctUntilChanged().drop(1).onEach { reload() }.launchIn(screenModelScope)
        // fork: Customize, the filter editor or "Reset all to system defaults" changed Home's rows
        filterRepository.getFilters().distinctUntilChanged().drop(1).onEach { reload() }.launchIn(screenModelScope)

        // fork: once changes stop coming, so a scan on the server doesn't reload Home every few seconds
        reloadJobsFlow.settled().onEach {
            reloadEventsEnabled.first { it }
            load()
        }.launchIn(screenModelScope)
    }

    fun reload() {
        screenModelScope.launch { load() }
    }

    /** fork: pull-to-refresh: reload, and catch the device's copy of the Komga library up in the background */
    fun pullToRefresh() {
        refreshKomgaCopy()
        reload()
    }

    /** fork: Home as it was shown the last time, at once; false when nothing was kept for these libraries. */
    private suspend fun showRemembered(): Boolean {
        val home = remembered?.let { runCatching { it.load() }.getOrNull() } ?: return false
        return showKept(home, filterRepository.getFilters().first().filterNot { it.hidden })
    }

    /** [home] as kept, on the [shown] rows; false when nothing of it fits them. */
    private fun showKept(home: RememberedHome, shown: List<HomeScreenFilter>): Boolean {
        val shelves = shown.mapNotNull { filter ->
            val kept = home.shelves.firstOrNull { it.isFor(filter) } ?: return@mapNotNull null
            when (filter) {
                is BooksHomeScreenFilter -> BookFilterData(kept.books.orEmpty(), filter)
                is SeriesHomeScreenFilter -> SeriesFilterData(kept.series.orEmpty(), filter)
            }
        }
        if (shelves.isEmpty() && home.hero == null) return false
        hero.value = home.hero?.let { HomeHero(it.book, it.upNext) }
        heroLocal.value = home.heroLocal?.let { HomeHero(it.book, it.upNext) }
        currentFilters.value = shelves
        mutableState.value = LoadState.Success(Unit)
        return true
    }

    /**
     * fork: brings Home shown from what was kept up to date in place. Not answering, it stays as it is (no error
     * page over it): the server check says what's wrong and switches to the downloads when it's down.
     */
    private fun refreshRemembered() {
        refreshing.value = true
        screenModelScope.launch {
            try {
                load(quiet = true)
            } finally {
                refreshing.value = false
            }
        }
    }

    private suspend fun load(quiet: Boolean = false) {
        if (quiet) {
            try {
                loadShelves(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Home not refreshed; it shows what it showed the last time" }
                mutableState.value = LoadState.Success(Unit)
            }
            return
        }
        appNotifications.runCatchingToNotifications { loadShelves() }
            .onFailure { mutableState.value = LoadState.Error(it) }
    }

    /** [showLoading] false: Home shows what it showed the last time meanwhile (the bud by its title breathes). */
    private suspend fun loadShelves(showLoading: Boolean = true) {
        if (showLoading) mutableState.value = LoadState.Loading

        val heroJob = screenModelScope.async {
            runCatching { loadHeroes() }
                .onFailure { logger.warn(it) { "Continue reading card not loaded" } }
                .getOrNull()
        }
        // fork: each shelf loads on its own: one that fails keeps what it showed before (or shows that it
        // couldn't load, with Try again) and the others stay. Only every shelf failing (the server's in
        // trouble) shows Home's error; one failing shelf took all of Home down
        val before = currentFilters.value
        val shown = filterRepository.getFilters().first().filterNot { it.hidden }
        val loaded = shown
            .map { filter -> screenModelScope.async { filter to runCatching { fetchFilterData(filter) } } }
            .awaitAll()
        val failures = loaded.mapNotNull { (_, result) -> result.exceptionOrNull() }
        failures.forEach { if (it is CancellationException) throw it }
        if (shown.isNotEmpty() && failures.size == shown.size) throw failures.first()
        val filters = loaded.map { (filter, result) ->
            result.getOrElse {
                logger.warn(it) { "Home shelf ${filter.label} not loaded" }
                failedShelf(filter, before.firstOrNull { old -> old.filter.order == filter.order })
            }
        }
        // the card first: the list keeps its place on the first shelf, so a card added later would sit above
        // the top of the screen
        // fork: a card that didn't load keeps what it showed (like a shelf); it went blank
        val heroes = heroJob.await()
        if (heroes != null) {
            hero.value = heroes.first
            heroLocal.value = heroes.second
        }
        if (localOnly.value) loadUnstartedLocal()
        currentFilters.value = filters

        mutableState.value = LoadState.Success(Unit)
        keep(filters, hero.value, heroLocal.value)
    }

    /** fork: what Home shows now, for the next start; shelves that didn't load keep what they showed before. */
    private suspend fun keep(filters: List<HomeFilterData>, hero: HomeHero?, heroLocal: HomeHero?) {
        val remembered = remembered ?: return
        val home = RememberedHome(
            shelves = filters.map { data ->
                when (data) {
                    is BookFilterData -> RememberedShelf(data.filter, books = data.books)
                    is SeriesFilterData -> RememberedShelf(data.filter, series = data.series)
                }
            },
            hero = hero?.let { RememberedHero(it.book, it.upNext) },
            heroLocal = heroLocal?.let { RememberedHero(it.book, it.upNext) },
        )
        try {
            remembered.keep(home)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Home not kept for the next start" }
        }
    }

    private val libraryIds = libraries.ifEmpty { null }

    /** A shelf whose load failed: what it showed before (when it's the same shelf), else nothing, marked failed. */
    private fun failedShelf(filter: HomeScreenFilter, before: HomeFilterData?): HomeFilterData = when (filter) {
        is BooksHomeScreenFilter -> BookFilterData(
            books = (before as? BookFilterData)?.takeIf { it.filter == filter }?.books.orEmpty(),
            filter = filter,
            failed = true,
        )

        is SeriesHomeScreenFilter -> SeriesFilterData(
            series = (before as? SeriesFilterData)?.takeIf { it.filter == filter }?.series.orEmpty(),
            filter = filter,
            failed = true,
        )
    }

    /** A shelf's own filter, narrowed to Home's libraries. */
    private fun inLibrary(condition: KomgaSearchCondition.BookCondition?): KomgaSearchCondition.BookCondition? {
        if (libraries.isEmpty()) return condition
        val library = allOfBooks { inLibraries(libraries) }.toBookCondition()
        return if (condition == null) library else KomgaSearchCondition.AllOfBook(listOf(library, condition))
    }

    private fun inLibrary(condition: KomgaSearchCondition.SeriesCondition?): KomgaSearchCondition.SeriesCondition? {
        if (libraries.isEmpty()) return condition
        val library = allOfSeries { inLibraries(libraries) }.toSeriesCondition()
        return if (condition == null) library else KomgaSearchCondition.AllOfSeries(listOf(library, condition))
    }

    private suspend fun fetchFilterData(filter: HomeScreenFilter): HomeFilterData {
        return when (filter) {
            is BooksHomeScreenFilter.CustomFilter -> {
                val books = bookApi.getBookList(
                    search = KomgaBookSearch(inLibrary(filter.filter), filter.textSearch),
                    pageRequest = filter.pageRequest
                ).content

                BookFilterData(books = books, filter = filter)
            }

            is BooksHomeScreenFilter.OnDeck -> {
                val books = bookApi
                    .getBooksOnDeck(libraryIds = libraryIds, pageRequest = KomgaPageRequest(size = filter.pageSize))
                    .content
                BookFilterData(books, filter)
            }

            is SeriesHomeScreenFilter.CustomFilter -> {
                val series = seriesApi.getSeriesList(
                    search = KomgaSeriesSearch(inLibrary(filter.filter), filter.textSearch),
                    pageRequest = filter.pageRequest
                ).content

                SeriesFilterData(series = series, filter = filter)
            }

            is SeriesHomeScreenFilter.RecentlyAdded -> {
                val series = seriesApi.getNewSeries(
                    libraryIds = libraryIds,
                    oneshot = false,
                    pageRequest = KomgaPageRequest(size = filter.pageSize)
                ).content
                SeriesFilterData(
                    series = series,
                    filter = filter
                )
            }

            is SeriesHomeScreenFilter.RecentlyUpdated -> {
                val series = seriesApi.getUpdatedSeries(
                    libraryIds = libraryIds,
                    oneshot = false,
                    pageRequest = KomgaPageRequest(size = filter.pageSize)
                ).content
                SeriesFilterData(
                    series = series,
                    filter = filter
                )
            }
        }

    }

    /**
     * The most recently read unfinished book (and the most recent one that's downloaded, for On this device), each
     * with up to three books after it in its series.
     */
    private suspend fun loadHeroes(): Pair<HomeHero?, HomeHero?> {
        val reading = bookApi.getBookList(
            conditionBuilder = allOfBooks {
                inLibraries(libraries)
                readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) }
            },
            fullTextSearch = null,
            pageRequest = KomgaPageRequest(size = 30, sort = KomgaSort.KomgaBooksSort.byReadDateDesc()),
        ).content
        val all = reading.firstOrNull()?.let { heroFor(it) }
        val local = reading.firstOrNull { it.downloaded }?.let { if (it.id == all?.book?.id) all else heroFor(it) }
        return all to local
    }

    private suspend fun heroFor(book: KomeliaBook): HomeHero {
        val upNext = runCatching {
            bookApi.upNextAfter(book.seriesId, book.metadata.numberSort, count = 3)
        }.getOrDefault(emptyList())
        return HomeHero(book, upNext)
    }

    fun setLocalOnly(local: Boolean) {
        localOnly.value = local
        if (local) screenModelScope.launch { loadUnstartedLocal() }
    }

    /** Unread books of the series that have downloads, keeping the downloaded ones. */
    private suspend fun loadUnstartedLocal() {
        val seriesIds = downloadedSeries?.value?.keys?.toList().orEmpty()
        if (seriesIds.isEmpty()) {
            unstartedLocal.value = emptyList()
            return
        }
        unstartedLocal.value = runCatching {
            bookApi.getBookList(
                conditionBuilder = allOfBooks {
                    inLibraries(libraries)
                    readStatus { isEqualTo(KomgaReadStatus.UNREAD) }
                    anyOf { seriesIds.forEach { id -> seriesId { isEqualTo(id) } } }
                },
                fullTextSearch = null,
                pageRequest = KomgaPageRequest(unpaged = true, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
            ).content.filter { it.downloaded }
        }.onFailure { logger.warn(it) { "Downloaded, not started not loaded" } }.getOrDefault(emptyList())
    }

    fun seriesMenuActions() = SeriesMenuActions(seriesApi, appNotifications, taskEmitter, screenModelScope)
    fun bookMenuActions() = BookMenuActions(bookApi, appNotifications, screenModelScope, taskEmitter)

    fun stopKomgaEventsHandler() {
        reloadEventsEnabled.value = false
    }

    fun startKomgaEventsHandler() {
        reloadEventsEnabled.value = true
    }

    private fun startKomgaEventListener() {
        komgaEvents.onEach { event ->
            when (event) {
                is BookEvent,
                is SeriesEvent,
                is ReadProgressEvent,
                is ReadProgressSeriesEvent -> reloadJobsFlow.tryEmit(Unit)

                else -> {}
            }
        }.launchIn(screenModelScope)
    }

    fun onFilterChange(number: Int) {
        this.activeFilterNumber.value = number
    }

}

/** fork: Home as it was shown the last time, for one server and choice of libraries. */
class RememberedHomes(
    val load: suspend () -> RememberedHome?,
    val keep: suspend (RememberedHome) -> Unit,
    /** what [load] gives, if it is at hand without waiting (for Home's first frame); null otherwise */
    val atHand: () -> RememberedHome? = { null },
)
