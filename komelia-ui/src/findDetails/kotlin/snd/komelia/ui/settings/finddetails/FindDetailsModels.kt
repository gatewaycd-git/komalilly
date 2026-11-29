// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.finder.BookDetailsSaver
import snd.komelia.finder.FinderSource
import snd.komelia.finder.KomgaBookCopyStore
import snd.komelia.finder.KomgaSeriesDetails
import snd.komelia.finder.OwnEntryMatching
import snd.komelia.finder.SourceLinks
import snd.komelia.finder.SourceRef
import snd.komelia.finder.SourceResult
import snd.komelia.finder.SourceSeries
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.DependencyContainer
import snd.komelia.ui.settings.finddetails.FindDetailsSheetViewModel.SaveBlock as FindDetailsBlock
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent

/** The sources in [names] (as settings keep them), by the names people know them by. */
fun findDetailsSourceNames(names: Set<String>): List<String> =
    FinderSource.entries.filter { it.name in names }.map { it.displayName }

/** What Find details' windows and settings page work with, made from the app's dependencies. */
class FindDetailsModels(
    private val dependencies: DependencyContainer,
    private val komgaApi: () -> KomgaApi,
    private val settingsScope: CoroutineScope,
) {
    private val appRepositories = dependencies.appRepositories

    /**
     * A library run picks up after a restart without its window being opened, once Find details is ready and the
     * server can be reached (its series are read from there; offline every lookup would fail).
     */
    fun start() {
        settingsScope.launch {
            val findDetails = dependencies.findDetails ?: return@launch
            combine(
                findDetails.ready,
                dependencies.komgaSharedState.authenticatedUser,
                dependencies.isOffline,
                dependencies.serverDownFallback,
            ) { ready, user, offline, down -> ready && user != null && !offline && !down }
                .first { it }
            findDetailsRun?.load()
        }
    }

    fun getFindDetailsSheetViewModel(
        series: KomeliaSeries,
        scope: CoroutineScope,
    ) = FindDetailsSheetViewModel(
        findDetails = checkNotNull(dependencies.findDetails),
        bookApi = komgaApi().bookApi,
        seriesApi = komgaApi().seriesApi,
        localDetails = dependencies.offlineDependencies?.localSeriesDetails,
        komgaDetails = appRepositories.findDetailsCopiesRepository?.let { copies ->
            KomgaSeriesDetails(
                seriesApi = komgaApi().seriesApi,
                bookApi = komgaApi().bookApi,
                copies = copies,
                server = { appRepositories.settingsRepository.getServerUrl().first() },
            )
        },
        komgaBlock = findDetailsKomgaBlock(scope, series.libraryId),
        initial = series,
        scope = scope,
        onCoverChanged = {
            dependencies.komgaEvents.emitEvent(
                KomgaEvent.ThumbnailSeriesAdded(seriesId = series.id, selected = true)
            )
        },
        books = bookDetailsSaver(),
    )

    /** Saves and puts back books' details; their undo copies sit next to local books, or in the app for Komga's. */
    private fun bookDetailsSaver(): BookDetailsSaver? {
        val copies = appRepositories.findDetailsCopiesRepository ?: return null
        val offline = dependencies.offlineDependencies
        val komgaStore = KomgaBookCopyStore(
            copies, server = { appRepositories.settingsRepository.getServerUrl().first() },
        )
        return BookDetailsSaver(komgaApi().bookApi, storeFor = { id ->
            val local = offline?.localSeriesDetails?.isLocal(id) == true
            if (local) checkNotNull(offline?.localBookCopies) else komgaStore
        })
    }

    /** Why a Komga series or book can't be saved right now: Komga is written on the server, by an admin. */
    private fun findDetailsKomgaBlock(
        scope: CoroutineScope,
        libraryId: KomgaLibraryId? = null,
    ) = combine(
        dependencies.isOffline,
        dependencies.serverDownFallback,
        dependencies.komgaSharedState.authenticatedUser,
        dependencies.offlineDependencies?.serverConnections?.accounts ?: flowOf(emptyMap()),
    ) { offline, serverDown, shownUser, accounts ->
        // fork (several servers, step 7): the server it is on
        val owner = libraryId?.let { dependencies.offlineDependencies?.itemOwners?.ofLibrary(it) }
        val isOther = owner != null && owner.signedIn && owner.url != dependencies.komgaSharedState.serverUrl.value
        val user = if (isOther) accounts[owner.url] else shownUser
        when {
            offline || (serverDown && !isOther) || (isOther && user == null) -> FindDetailsBlock.OFFLINE
            user?.roleAdmin() != true -> FindDetailsBlock.NOT_ADMIN
            else -> null
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Find details for many series at once: one run for the whole app, kept as long as it lives. */
    private val findDetailsRun: FindDetailsRun? by lazy {
        val findDetails = dependencies.findDetails ?: return@lazy null
        FindDetailsRun(
            search = { id ->
                val series = komgaApi().seriesApi.getOneSeries(id)
                findDetails.search.search(
                    seriesCluesOf(series, komgaApi().bookApi), null,
                )
            },
            comicVineWait = { findDetails.comicVineUsage().nextFreeIn },
            copies = appRepositories.findDetailsCopiesRepository,
            server = { appRepositories.settingsRepository.getServerUrl().first() },
            scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            severalEntries = { id ->
                val titles = komgaApi().bookApi.getBookList(
                    allOfBooks { seriesId { isEqualTo(id) } },
                    pageRequest = KomgaPageRequest(size = 1000),
                ).content.map { it.metadata.title }
                OwnEntryMatching.looksLikeSeveralEntries(titles)
            },
        )
    }
    private val findDetailsRunBlock by lazy { findDetailsKomgaBlock(settingsScope) }

    fun getFindDetailsRunViewModel(
        scope: CoroutineScope,
    ): FindDetailsRunViewModel? {
        val run = findDetailsRun ?: return null
        val findDetails = dependencies.findDetails ?: return null
        val copies = appRepositories.findDetailsCopiesRepository ?: return null
        val offline = dependencies.offlineDependencies
        val server: suspend () -> String = { appRepositories.settingsRepository.getServerUrl().first() }
        val komgaSaver = KomgaSeriesDetails(
            seriesApi = komgaApi().seriesApi, bookApi = komgaApi().bookApi, copies = copies, server = server,
        )
        val komgaBooks = KomgaBookCopyStore(copies, server)
        return FindDetailsRunViewModel(
            run = run,
            findDetails = findDetails,
            seriesApi = komgaApi().seriesApi,
            bookApi = komgaApi().bookApi,
            saverFor = { id ->
                val local = offline?.localSeriesDetails?.takeIf { it.isLocal(id) }
                when {
                    local != null -> local
                    findDetailsRunBlock.value != null -> null
                    else -> komgaSaver
                }
            },
            bookSaver = BookDetailsSaver(komgaApi().bookApi, storeFor = { id ->
                val local = offline?.localSeriesDetails?.isLocal(id) == true
                if (local) checkNotNull(offline?.localBookCopies) else komgaBooks
            }),
            scope = scope,
        )
    }

    suspend fun turnOnFindDetails() {
        dependencies.findDetails?.setEnabled(true)
    }

    /** Find details is switched on (the book sheet explains itself when it isn't). */
    /** On with at least one source switched on. */
    fun findDetailsReady(): Flow<Boolean> =
        dependencies.findDetails?.ready ?: flowOf(false)

    fun findDetailsEnabled(): Flow<Boolean> =
        dependencies.findDetails?.enabled ?: flowOf(false)

    /**
     * Find details for one [book], from its own menu: the series' ComicVine link (saved by a Find details save on
     * the series) gives the entry its books are matched in. Null when the series has none (find details for the
     * series first) or the source can't be reached.
     */
    suspend fun getFindDetailsBookViewModel(
        book: KomeliaBook,
        scope: CoroutineScope,
    ): FindDetailsBooksViewModel? {
        val findDetails = dependencies.findDetails ?: return null
        val series = runCatching { komgaApi().seriesApi.getOneSeries(book.seriesId) }.getOrNull() ?: return null
        val ref = series.metadata.links.firstNotNullOfOrNull { link ->
            SourceLinks.parse(link.url)
                ?.takeIf {
                    findDetails.finder.knowsBooks(it.source) && it.kind == SourceRef.Kind.SERIES
                }
        } ?: return null
        val match = (findDetails.finder.lookUp(ref) as? SourceResult.Found)?.series?.firstOrNull()
            ?: return null
        val local = dependencies.offlineDependencies?.localSeriesDetails?.isLocal(series.id) == true
        val block: StateFlow<FindDetailsBlock?> =
            if (local) MutableStateFlow(null)
            else findDetailsKomgaBlock(scope, series.libraryId)
        return getFindDetailsBooksViewModel(series.id, series.libraryId, match, block, scope, onlyBook = book.id)
    }

    /**
     * A book's own Find details when its series has no ComicVine link: it searches for its own entry (an event
     * collected as one series is several entries). Null without Find details or a place for undo copies.
     */
    suspend fun getFindDetailsBookSearch(
        book: KomeliaBook,
        scope: CoroutineScope,
    ): FindDetailsBookSearch? {
        val findDetails = dependencies.findDetails ?: return null
        if (appRepositories.findDetailsCopiesRepository == null) return null
        val series = runCatching { komgaApi().seriesApi.getOneSeries(book.seriesId) }.getOrNull() ?: return null
        val local = dependencies.offlineDependencies?.localSeriesDetails?.isLocal(series.id) == true
        val block: StateFlow<FindDetailsBlock?> =
            if (local) MutableStateFlow(null)
            else findDetailsKomgaBlock(scope, series.libraryId)
        return FindDetailsBookSearch(
            book = book,
            findDetails = findDetails,
            open = { match, number ->
                getFindDetailsBooksViewModel(
                    series.id, series.libraryId, match, block, scope, onlyBook = book.id, ownEntryNumber = number,
                )
            },
            scope = scope,
        )
    }

    /**
     * Find details book by book for [seriesId], matched to [match]; null where the books' undo copies have nowhere
     * to go (the web app).
     */
    fun getFindDetailsBooksViewModel(
        seriesId: KomgaSeriesId,
        libraryId: KomgaLibraryId,
        /** Null: each book looks for its own entry (an event collected as one series). */
        match: SourceSeries?,
        saveBlock: StateFlow<FindDetailsBlock?>,
        scope: CoroutineScope,
        onlyBook: KomgaBookId? = null,
        ownEntryNumber: String? = null,
    ): FindDetailsBooksViewModel? {
        val saver = bookDetailsSaver() ?: return null
        return FindDetailsBooksViewModel(
            findDetails = checkNotNull(dependencies.findDetails),
            bookApi = komgaApi().bookApi,
            saver = saver,
            seriesId = seriesId,
            match = match,
            saveBlock = saveBlock,
            scope = scope,
            onlyBook = onlyBook,
            ownEntryNumber = ownEntryNumber,
            onCoversChanged = {
                dependencies.komgaEvents.emitEvent(
                    KomgaEvent.SeriesChanged(seriesId = seriesId, libraryId = libraryId),
                )
            },
        )
    }

    fun getFindDetailsSettingsViewModel() =
        FindDetailsSettingsViewModel(checkNotNull(dependencies.findDetails))
}
