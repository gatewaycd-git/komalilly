// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series

import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import snd.komelia.komga.api.model.KomeliaBook
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaCollectionsApi
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.KomfSettingsRepository
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.collection.SeriesCollectionsState
import snd.komelia.ui.common.cards.DEFAULT_CARD_WIDTH
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.series.mangabaka.state.MangaBakaMetadataState
import snd.komf.api.mangabaka.KomfMangaBakaTag
import snd.komf.client.KomfMangaBakaClient
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

private val logger = KotlinLogging.logger {}

class SeriesViewModel(
    series: KomeliaSeries?,
    private val libraries: StateFlow<List<KomgaLibrary>>,
    private val seriesId: KomgaSeriesId,
    private val notifications: AppNotifications,
    private val events: SharedFlow<KomgaEvent>,
    private val seriesApi: KomgaSeriesApi,
    private val taskEmitter: OfflineTaskEmitter?,
    private val offlineBookRepository: OfflineBookRepository?,
    private val komfMangaBakaClient: KomfMangaBakaClient,
    private val komfSettingsRepository: KomfSettingsRepository,
    private val bookApi: KomgaBookApi,
    collectionApi: KomgaCollectionsApi,
    referentialApi: KomgaReferentialApi,
    settingsRepository: CommonSettingsRepository,
    defaultTab: SeriesTab,
    /** Online only: lists this series' other books for offline use when some of them are downloaded. */
    private val refreshOfflineSiblings: (suspend () -> Unit)? = null,
    /** fork (24 Dec): the page is built anew as its server went away or came back: the series given is from before. */
    private val isOld: Boolean = false,
) : StateScreenModel<LoadState<Unit>>(Uninitialized) {

    private val reloadEventsEnabled = MutableStateFlow(true)
    private val reloadJobsFlow = MutableSharedFlow<Unit>(1, 0, BufferOverflow.DROP_OLDEST)

    val series = MutableStateFlow(series?.withSortedTags())

    /** Books of this series downloaded to this device; null when offline features aren't available. */
    val downloadedBooksCount = MutableStateFlow<Int?>(null)

    /**
     * The series page's main button: the first book (by number) that isn't finished, or the first book again
     * when everything is read. Null until known, or when it can't be loaded (e.g. the server is down).
     */
    val nextRead = MutableStateFlow<NextRead?>(null)

    /** fork: [nextRead] isn't known yet (the first look hasn't ended): the Read button keeps its place meanwhile. */
    val nextReadLoading = MutableStateFlow(true)

    suspend fun refreshNextRead() {
        try {
            findNextRead()
        } finally {
            nextReadLoading.value = false
        }
    }

    private suspend fun findNextRead() {
        val books = runCatching {
            bookApi.getBookList(
                conditionBuilder = allOfBooks { seriesId { isEqualTo(seriesId) } },
                fullTextSearch = null,
                pageRequest = KomgaPageRequest(unpaged = true, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
            ).content
        }.getOrNull() ?: return
        if (books.isEmpty()) {
            nextRead.value = null
            return
        }
        // the book you're actually reading: the most recently read one that isn't finished (not simply the
        // lowest-numbered unfinished one); otherwise the first unread book; otherwise start over
        val reading = books.filter { it.readProgress?.completed == false }
            .maxByOrNull { it.readProgress!!.lastModified }
        val firstUnread = books.firstOrNull { it.readProgress == null }
        nextRead.value = when {
            reading != null -> NextRead(reading, NextRead.Kind.CONTINUE)
            firstUnread != null -> NextRead(firstUnread, NextRead.Kind.START)
            else -> NextRead(books.first(), NextRead.Kind.AGAIN)
        }
    }

    suspend fun refreshDownloadedCount() {
        val repository = offlineBookRepository ?: return
        downloadedBooksCount.value = repository.findAll(seriesId).count { it.fileDownloaded }
    }
    private val mangaBakaTags = MutableStateFlow<List<KomfMangaBakaTag>?>(null)
    val mangaBakaState = this.series.map { series ->
        series?.mangaBakaMetadata?.let {
            MangaBakaMetadataState(
                metadata = it,
                allTags = mangaBakaTags,
                coroutineScope = screenModelScope
            )
        }
    }.stateIn(screenModelScope, SharingStarted.Lazily, null)

    val library = MutableStateFlow<KomgaLibrary?>(null)
    var currentTab by mutableStateOf(defaultTab)
    val cardWidth = settingsRepository.getCardWidth().map { it.dp }
        .stateIn(screenModelScope, Eagerly, DEFAULT_CARD_WIDTH.dp)

    val booksState = SeriesBooksState(
        series = this.series,
        settingsRepository = settingsRepository,
        notifications = notifications,
        bookApi = bookApi,
        events = events,
        screenModelScope = screenModelScope,
        cardWidth = cardWidth,
        referentialApi = referentialApi,
        taskEmitter = taskEmitter
    )
    val collectionsState = SeriesCollectionsState(
        series = this.series,
        notifications = notifications,
        seriesApi = seriesApi,
        collectionApi = collectionApi,
        events = events,
        screenModelScope = screenModelScope,
        cardWidth = cardWidth,
    )

    suspend fun initialize() {
        if (state.value !is Uninitialized) return

        // keep the offline copy of a partly downloaded series complete (new or never-listed books)
        screenModelScope.launch {
            refreshDownloadedCount()
            if ((downloadedBooksCount.value ?: 0) > 0) {
                runCatching { refreshOfflineSiblings?.invoke() }
                refreshDownloadedCount()
            }
        }

        val providedSeries = series.value
        if (providedSeries == null) loadSeries()
        else {
            runCatching {
                library.value = getLibraryOrThrow(providedSeries)
                mutableState.value = Success(Unit)
            }.onFailure { mutableState.value = Error(it) }
        }

        notifications.runCatchingToNotifications {
            val komfEnabled = komfSettingsRepository.getKomfEnabled().first()
            val mangaBakaEnabled = komfSettingsRepository.getMangaBakaEnabled().first()
            if (komfEnabled && mangaBakaEnabled) {
                mangaBakaTags.value = komfMangaBakaClient.getTags()
            }
        } // fork: MangaBaka's tags are extras: when Komf doesn't answer, the notice says so and the page stays
        // (it turned the whole series page into an error)

        series.filterNotNull()
            .combine(libraries) { series, libraries ->
                val newLibrary = libraries.firstOrNull { it.id == series.libraryId }
                library.value = newLibrary
            }.launchIn(screenModelScope)

        booksState.initialize()
        collectionsState.initialize()
        startKomgaEventListener()
        if (isOld && providedSeries != null) screenModelScope.launch { refreshShownSeries() }
        screenModelScope.launch { refreshNextRead() }

        reloadJobsFlow.onEach {
            reloadEventsEnabled.first { it }
            loadSeries()
        }.launchIn(screenModelScope)
    }

    fun reload() {
        screenModelScope.launch {
            mutableState.value = Loading
            loadSeries()
            booksState.reload()
        }
    }

    fun seriesMenuActions() = SeriesMenuActions(seriesApi, notifications, taskEmitter, screenModelScope, bookApi)

    fun onTabChange(tab: SeriesTab) {
        this.currentTab = tab
    }


    /** fork (24 Dec): the series shown, as it is now (see BookViewModel); when it can't be had, that stays. */
    private suspend fun refreshShownSeries() {
        try {
            series.value = seriesApi.getOneSeries(seriesId).withSortedTags()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.info(e) { "Series $seriesId stays as it was shown" }
        }
    }

    private suspend fun loadSeries() {
        notifications.runCatchingToNotifications {
            mutableState.value = Loading
            val series = seriesApi.getOneSeries(seriesId)
            this.series.value = series.withSortedTags()
            this.library.value = getLibraryOrThrow(series)

            mutableState.value = Success(Unit)

        }.onFailure { mutableState.value = Error(it) }
    }

    private fun getLibraryOrThrow(series: KomeliaSeries): KomgaLibrary {
        val library = this.libraries.value.firstOrNull { it.id == series.libraryId }
        if (library == null) {
            throw IllegalStateException("Failed to find library for series ${series.metadata.title}")
        }
        return library

    }

    fun stopKomgaEventHandler() {
        reloadEventsEnabled.value = false
        booksState.stopKomgaEventHandler()
        collectionsState.stopKomgaEventHandler()
    }

    fun startKomgaEventHandler() {
        reloadEventsEnabled.value = true
        booksState.startKomgaEventHandler()
        collectionsState.startKomgaEventHandler()
    }

    private fun startKomgaEventListener() {
        events.onEach { event ->
            when (event) {
                is KomgaEvent.SeriesChanged -> if (event.seriesId == seriesId) {
                    reloadJobsFlow.tryEmit(Unit)
                    screenModelScope.launch { refreshNextRead() }
                }

                is KomgaEvent.ReadProgressChanged, is KomgaEvent.ReadProgressDeleted ->
                    screenModelScope.launch { refreshNextRead() }
                else -> {}
            }
        }.launchIn(screenModelScope)
    }

    data class NextRead(val book: KomeliaBook, val kind: Kind) {
        enum class Kind { START, CONTINUE, AGAIN }
    }

    enum class SeriesTab {
        BOOKS,
        /** fork: the series' details (About, People, Tags, Links), in the layout picked in Appearance */
        DETAILS,
        COLLECTIONS
    }

    private fun KomeliaSeries.withSortedTags() = this.copy(
        metadata = this.metadata.copy(
            tags = this.metadata.tags.sorted(),
            genres = this.metadata.genres.sorted()
        )
    )
}
