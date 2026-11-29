// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import kotlinx.coroutines.flow.flow
import snd.komelia.ServerLibraries
import snd.komelia.api.RemoteUserApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.settings.hub.SettingsReset
import snd.komelia.ui.settings.finddetails.FindDetailsSheetViewModel.SaveBlock as FindDetailsBlock
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.settings.local.LocalLibrariesViewModel
import kotlinx.coroutines.flow.SharedFlow
import snd.komelia.offline.sync.DownloadsMover
import snd.komelia.ui.settings.offline.downloads.DownloadedSeriesCounts
import kotlinx.coroutines.launch
import snd.komelia.ui.settings.offline.downloads.KeepNextDownloader
import snd.komelia.ui.settings.offline.storage.StorageViewModel
import snd.komelia.ui.settings.offline.downloads.DownloadsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import snd.komelia.api.HiddenLibrariesKomgaApi
import snd.komelia.ui.settings.accounts.AccountsLibrariesViewModel
import snd.komelia.api.SwitchingKomgaApi
import snd.komelia.komga.api.KomgaApi
import snd.komelia.ui.heartbeat.ServerAvailability
import snd.komelia.ui.heartbeat.ServerHeartbeatState
import snd.komelia.ui.reader.OutdatedCopyCheck

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.book.BookViewModel
import snd.komelia.ui.collection.CollectionViewModel
import snd.komelia.ui.color.ColorCorrectionViewModel
import snd.komelia.ui.common.menus.bulk.BookBulkActions
import snd.komelia.ui.common.menus.bulk.CollectionBulkActions
import snd.komelia.ui.common.menus.bulk.ReadListBulkActions
import snd.komelia.ui.common.menus.bulk.SeriesBulkActions
import snd.komelia.ui.dialogs.book.edit.BookEditDialogViewModel
import snd.komelia.ui.dialogs.book.editbulk.BookBulkEditDialogViewModel
import snd.komelia.ui.dialogs.collectionadd.AddToCollectionDialogViewModel
import snd.komelia.ui.dialogs.collectionedit.CollectionEditDialogViewModel
import snd.komelia.ui.dialogs.filebrowser.FileBrowserDialogViewModel
import snd.komelia.ui.dialogs.komf.identify.KomfIdentifyDialogViewModel
import snd.komelia.ui.dialogs.komf.identify.KomfLibraryIdentifyViewmodel
import snd.komelia.ui.dialogs.komf.mangabaka.KomfMangaBakaLinkViewModel
import snd.komelia.ui.dialogs.komf.mangabaka.KomfMangaBakaUnlinkViewModel
import snd.komelia.ui.dialogs.komf.reset.KomfResetMetadataDialogViewModel
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogViewModel
import snd.komelia.ui.dialogs.oneshot.OneshotEditDialogViewModel
import snd.komelia.ui.dialogs.readlistadd.AddToReadListDialogViewModel
import snd.komelia.ui.dialogs.readlistedit.ReadListEditDialogViewModel
import snd.komelia.ui.dialogs.series.edit.SeriesEditDialogViewModel
import snd.komelia.ui.dialogs.series.editbulk.SeriesBulkEditDialogViewModel
import snd.komelia.ui.dialogs.user.PasswordChangeDialogViewModel
import snd.komelia.ui.dialogs.user.UserAddDialogViewModel
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel
import snd.komelia.ui.home.HomeFilterData
import snd.komelia.ui.home.HomeViewModel
import snd.komelia.ui.home.edit.FilterEditViewModel
import snd.komelia.ui.library.LibraryViewModel
import snd.komelia.ui.login.LoginViewModel
import snd.komelia.ui.login.offline.OfflineLoginViewModel
import snd.komelia.ui.oneshot.OneshotViewModel
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.reader.epub.EpubReaderViewModel
import snd.komelia.ui.reader.image.ReaderViewModel
import snd.komelia.ui.readlist.ReadListViewModel
import snd.komelia.ui.search.SearchViewModel
import snd.komelia.ui.series.SeriesViewModel
import snd.komelia.ui.series.SeriesViewModel.SeriesTab
import snd.komelia.ui.settings.account.AccountSettingsViewModel
import snd.komelia.ui.settings.analysis.MediaAnalysisViewModel
import snd.komelia.ui.settings.announcements.AnnouncementsViewModel
import snd.komelia.ui.settings.appearance.AppSettingsViewModel
import snd.komelia.ui.settings.authactivity.AuthenticationActivityViewModel
import snd.komelia.ui.settings.epub.EpubReaderSettingsViewModel
import snd.komelia.ui.settings.imagereader.ImageReaderSettingsViewModel
import snd.komelia.ui.settings.komf.KomfSharedState
import snd.komelia.ui.settings.komf.general.KomfSettingsViewModel
import snd.komelia.ui.settings.komf.jobs.KomfJobsViewModel
import snd.komelia.ui.settings.komf.mangabaka.KomfMangaBakaSettingsViewModel
import snd.komelia.ui.settings.komf.notifications.KomfNotificationSettingsViewModel
import snd.komelia.ui.settings.komf.processing.KomfProcessingSettingsViewModel
import snd.komelia.ui.settings.komf.providers.KomfProvidersSettingsViewModel
import snd.komelia.ui.settings.navigation.SettingsNavigationViewModel
import snd.komelia.ui.settings.offline.OfflineSettingsViewModel
import snd.komelia.ui.settings.server.ServerSettingsViewModel
import snd.komelia.ui.settings.users.UsersViewModel
import snd.komelia.ui.topbar.NotificationsState
import snd.komelia.ui.topbar.SearchBarState
import snd.komf.api.KomfServerLibraryId
import snd.komf.api.KomfServerSeriesId
import snd.komf.api.MediaServer
import snd.komf.api.MediaServer.KAVITA
import snd.komf.api.MediaServer.KOMGA
import snd.komga.client.book.KomgaBookId
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.readlist.KomgaReadList
import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.series.KomgaSeriesId
import snd.komelia.offline.local.LocalDevice
import snd.komga.client.user.KomgaUser

// One factory method per screen's view model: large because the app has many screens, not because it does much.
@Suppress("LargeClass")
class ViewModelFactory(
    private val dependencies: DependencyContainer,
    private val platformType: PlatformType,
) {
    private val appRepositories = dependencies.appRepositories
    // follows switches between the server and the downloaded data, so cached screens only need to reload
    // "Unavailable" (deleted) books and series are left out of every list unless Settings > Appearance says otherwise;
    // screens reload when that changes
    private val showDeleted = MutableStateFlow(false)
    private val settingsScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val komgaApi: KomgaApi by lazy {
        settingsScope.launch {
            appRepositories.settingsRepository.getShowDeleted().collect { show ->
                val changed = showDeleted.value != show
                showDeleted.value = show
                if (changed) screenReloadEvents.tryEmit(Unit)
            }
        }
        HiddenLibrariesKomgaApi(
            inner = SwitchingKomgaApi(dependencies.komgaApi) { !showDeleted.value },
            hidden = { dependencies.komgaSharedState.hiddenLibraries.value },
            shown = { dependencies.komgaSharedState.libraries.value.map { it.id } },
        )
    }

    private val imageReaderCurrentBook = MutableStateFlow<KomgaBookId?>(null)
        .also { dependencies.colorCorrectionStep.setBookFlow(it) }
        .also { current ->
            // fork: remember the last book opened (also the next/previous one inside the reader) for
            // Appearance's preview, whether or not a page gets turned
            CoroutineScope(Dispatchers.Default + SupervisorJob()).launch {
                current.filterNotNull().collect { appRepositories.settingsRepository.putLastOpenedBookId(it.value) }
            }
        }

    private val komfSharedState = KomfSharedState(
        komfConfigClient = dependencies.komfClientFactory.configClient(),
        komgaServerClient = dependencies.komfClientFactory.mediaServerClient(KOMGA),
        kavitaServerClient = dependencies.komfClientFactory.mediaServerClient(KAVITA),
        notifications = dependencies.appNotifications,
    )

    /** What lists leave out: switched-off libraries (Komga or local) and, unless shown, unavailable books. */
    private val listScope: Flow<Any> = dependencies.komgaSharedState.hiddenLibraries
        .combine(showDeleted) { hidden, deleted -> hidden to deleted }

    val screenReloadEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = DROP_OLDEST)

    init {
        settingsScope.launch {
            // Komga libraries switched off in Settings > Accounts & libraries: out of the menu and every list
            appRepositories.settingsRepository.getHiddenLibraries().collect { ids ->
                val hidden = ids.map { KomgaLibraryId(it) }.toSet()
                val changed = dependencies.komgaSharedState.hiddenLibraries.value != hidden
                dependencies.komgaSharedState.setHiddenLibraries(hidden)
                if (changed) screenReloadEvents.tryEmit(Unit)
            }
        }
        // fork: a library run picks up after a restart without its window being opened, once Find details is ready
        // and the server can be reached (its series are read from there; offline every lookup would fail)
        settingsScope.launch {
            val findDetails = dependencies.findDetails ?: return@launch
            kotlinx.coroutines.flow.combine(
                findDetails.ready,
                dependencies.komgaSharedState.authenticatedUser,
                dependencies.isOffline,
                dependencies.serverDownFallback,
            ) { ready, user, offline, down -> ready && user != null && !offline && !down }
                .first { it }
            findDetailsRun?.load()
        }
    }

    fun getLibraryViewModel(libraryIds: List<KomgaLibraryId>): LibraryViewModel {
        return LibraryViewModel(
            libraryApi = komgaApi.libraryApi,
            collectionApi = komgaApi.collectionsApi,
            readListsApi = komgaApi.readListApi,
            seriesApi = komgaApi.seriesApi,
            bookApi = komgaApi.bookApi,
            referentialApi = komgaApi.referentialApi,

            appNotifications = dependencies.appNotifications,
            komgaEvents = dependencies.komgaEvents.events,
            libraryFlow = getLibraryFlow(libraryIds.singleOrNull()),
            libraries = MutableStateFlow(libraryIds),
            settingsRepository = appRepositories.settingsRepository,
            taskEmitter = dependencies.offlineDependencies?.taskEmitter,
            refreshKomgaCopy = ::refreshKomgaCopy,
            listScope = listScope,
        )
    }

    fun getHomeViewModel(libraryIds: List<KomgaLibraryId> = emptyList()): HomeViewModel {
        return HomeViewModel(
            libraries = libraryIds,
            seriesApi = komgaApi.seriesApi,
            bookApi = komgaApi.bookApi,
            appNotifications = dependencies.appNotifications,
            komgaEvents = dependencies.komgaEvents.events,
            filterRepository = appRepositories.homeScreenFilterRepository,
            taskEmitter = dependencies.offlineDependencies?.taskEmitter,
            downloadedSeries = getDownloadedSeriesCounts()?.counts,
            cardWidthFlow = getGridCardWidth(),
            refreshKomgaCopy = ::refreshKomgaCopy,
            listScope = listScope,
        )
    }

    /** fork: catches the Komga copy up in the background (pull-to-refresh); nothing when offline */
    private fun refreshKomgaCopy() {
        val user = dependencies.komgaSharedState.authenticatedUser.value ?: return
        dependencies.offlineDependencies?.komgaCopySync?.startIfNeeded(user)
    }

    fun getFilterEditViewModel(homeFilters: List<HomeFilterData>?): FilterEditViewModel {
        return FilterEditViewModel(
            initialFilters = homeFilters,
            appNotifications = dependencies.appNotifications,
            seriesApi = komgaApi.seriesApi,
            bookApi = komgaApi.bookApi,
            readListApi = komgaApi.readListApi,
            collectionApi = komgaApi.collectionsApi,
            referentialApi = komgaApi.referentialApi,
            filterRepository = appRepositories.homeScreenFilterRepository,
            libraries = getLibraries(),
            cardWidthFlow = getGridCardWidth(),
        )
    }

    fun getNavigationViewModel(): MainScreenViewModel {
        return MainScreenViewModel(
            libraryApi = komgaApi.libraryApi,
            appNotifications = dependencies.appNotifications,
            komgaEvents = dependencies.komgaEvents.events,
            screenReloadFlow = screenReloadEvents,
            searchBarState = SearchBarState(
                seriesApi = komgaApi.seriesApi,
                bookApi = komgaApi.bookApi,
                appNotifications = dependencies.appNotifications,
                libraries = dependencies.komgaSharedState.libraries
            ),
            notificationsState = NotificationsState(
                komgaEvents = dependencies.komgaEvents.events,
                bookDownloadEvents = dependencies.offlineDependencies?.bookDownloadEvents
            ),
            libraries = dependencies.komgaSharedState.libraries,
            settingsRepository = appRepositories.settingsRepository,
            localLibraries = dependencies.offlineDependencies?.localLibraries,
            savedServers = dependencies.offlineDependencies?.savedServers,
            serverUrl = appRepositories.settingsRepository.getServerUrl(),
            itemOwners = dependencies.offlineDependencies?.itemOwners,
            serverConnections = dependencies.offlineDependencies?.serverConnections,
            leaveForSignIn = dependencies.komgaSharedState::leaveForSignIn,
            listOwners = dependencies.listOwners,
            offlineSettingsRepository = dependencies.offlineDependencies?.repositories?.offlineSettingsRepository,
            taskEmitter = dependencies.offlineDependencies?.taskEmitter,
            serverHeartbeat = dependencies.serverHeartbeat,
            heartbeatActions = getServerHeartbeatState(),
            showingDownloads = dependencies.serverDownFallback,
            dataSource = dependencies.komgaApi,
            hasKomgaServer = {
                val servers = dependencies.offlineDependencies?.repositories?.mediaServerRepository
                servers == null || servers.findAll().any { !LocalDevice.isLocal(it.id) }
            },
        )
    }

    fun getSeriesViewModel(
        seriesId: KomgaSeriesId,
        series: KomeliaSeries? = null,
        defaultTab: SeriesTab? = null,
    ) = SeriesViewModel(
        seriesId = seriesId,
        series = series,
        libraries = dependencies.komgaSharedState.allLibraries,
        seriesApi = komgaApi.seriesApi,
        taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        offlineBookRepository = dependencies.offlineDependencies?.repositories?.bookRepository,
        komfMangaBakaClient = dependencies.komfClientFactory.mangaBaka(),
        komfSettingsRepository = dependencies.appRepositories.komfSettingsRepository,
        bookApi = komgaApi.bookApi,
        collectionApi = komgaApi.collectionsApi,
        notifications = dependencies.appNotifications,
        events = dependencies.komgaEvents.events,
        settingsRepository = appRepositories.settingsRepository,
        referentialApi = komgaApi.referentialApi,
        defaultTab = defaultTab ?: SeriesTab.BOOKS,
        refreshOfflineSiblings = dependencies.offlineDependencies?.let { offline ->
            suspend {
                // only against the series' real server: not in offline mode or while it doesn't answer
                val connection = offline.serverConnections?.ofSeries(seriesId)
                val user = connection?.user?.value
                if (user != null) connection.sync.bookImport.importSeriesSiblings(seriesId, user.id)
            }
        },
    )

    fun getBookViewModel(bookId: KomgaBookId, book: KomeliaBook?): BookViewModel {
        return BookViewModel(
            book = book,
            bookId = bookId,
            bookApi = komgaApi.bookApi,
            notifications = dependencies.appNotifications,
            komgaEvents = dependencies.komgaEvents.events,
            libraries = dependencies.komgaSharedState.allLibraries,
            settingsRepository = appRepositories.settingsRepository,
            readListApi = komgaApi.readListApi,
            taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        )
    }

    fun getOneshotViewModel(
        seriesId: KomgaSeriesId,
        series: KomeliaSeries? = null,
        book: KomeliaBook? = null,
    ) = OneshotViewModel(
        series = series,
        book = book,
        seriesId = seriesId,
        seriesApi = komgaApi.seriesApi,
        bookApi = komgaApi.bookApi,
        events = dependencies.komgaEvents.events,
        notifications = dependencies.appNotifications,
        libraries = dependencies.komgaSharedState.allLibraries,
        taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        settingsRepository = appRepositories.settingsRepository,
        readListApi = komgaApi.readListApi,
        collectionApi = komgaApi.collectionsApi,
    )

    fun getBookReaderViewModel(
        navigator: Navigator,
        markReadProgress: Boolean,
        bookSiblingsContext: BookSiblingsContext
    ): ReaderViewModel {
        return ReaderViewModel(
            bookApi = komgaApi.bookApi,
            seriesApi = komgaApi.seriesApi,
            readListApi = komgaApi.readListApi,
            navigator = navigator,
            appNotifications = dependencies.appNotifications,
            readerSettingsRepository = appRepositories.imageReaderSettingsRepository,
            imageLoader = dependencies.bookImageLoader,
            readerImageFactory = dependencies.readerImageFactory,
            currentBookId = imageReaderCurrentBook,
            colorCorrectionRepository = appRepositories.bookColorCorrectionRepository,
            colorCorrectionIsActive = dependencies.colorCorrectionStep.isActive,
            onnxRuntime = dependencies.onnxRuntime,
            panelDetector = dependencies.panelDetector,
            upscaler = dependencies.upscaler,
            bookSiblingsContext = bookSiblingsContext,
            markReadProgress = markReadProgress,
        )
    }

    fun getLoginViewModel(): LoginViewModel {
        return LoginViewModel(
            settingsRepository = appRepositories.settingsRepository,
            secretsRepository = appRepositories.secretsRepository,
            apiKeyStore = dependencies.apiKeyStore,
            komgaUserApi = dependencies.komgaApi.map { it.userApi },
            komgaLibraryApi = dependencies.komgaApi.map { it.libraryApi },
            komgaAuthState = dependencies.komgaSharedState,
            notifications = dependencies.appNotifications,
            platform = platformType,
            offlineUserRepository = dependencies.offlineDependencies?.repositories?.userRepository,
            offlineServerRepository = dependencies.offlineDependencies?.repositories?.mediaServerRepository,
            offlineSettingsRepository = dependencies.offlineDependencies?.repositories?.offlineSettingsRepository,
            offlineLibraries = dependencies.offlineDependencies?.offlineLibraries,
            serverHeartbeat = dependencies.serverHeartbeat,
            localLibraries = dependencies.offlineDependencies?.localLibraries,
            savedServers = dependencies.offlineDependencies?.savedServers,
            switchServer = dependencies.switchServer,
            refusesSignIn = { url ->
                connectionOf(url)?.status?.value == ServerConnection.Status.SIGN_IN_NEEDED
            },
        )
    }

    fun getOutdatedCopyCheck(): OutdatedCopyCheck? {
        val offlineDependencies = dependencies.offlineDependencies ?: return null
        return OutdatedCopyCheck(
            bookApi = komgaApi.bookApi,
            isOffline = dependencies.isOffline,
            enabled = offlineDependencies.repositories.offlineSettingsRepository.getCheckOutdatedDownloads(),
            taskEmitter = offlineDependencies.taskEmitter,
        )
    }

    private val sharedServerAvailability by lazy {
        ServerAvailability(
            heartbeat = dependencies.serverHeartbeat,
            isOffline = dependencies.isOffline,
            bookRepository = dependencies.offlineDependencies?.repositories?.bookRepository,
            scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            showingDownloads = dependencies.serverDownFallback,
            connections = dependencies.offlineDependencies?.serverConnections,
        )
    }

    fun getServerAvailability(): ServerAvailability = sharedServerAvailability

    // app-wide, so downloads requested anywhere show up on the Downloads screen
    private val sharedDownloadsTracker by lazy {
        dependencies.offlineDependencies?.let { offline ->
            DownloadsTracker(
                events = offline.bookDownloadEvents,
                taskEmitter = offline.taskEmitter,
                bookApi = komgaApi.bookApi,
                scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            )
        }
    }

    fun getDownloadsTracker(): DownloadsTracker? = sharedDownloadsTracker

    // app-wide: how many books of each series are downloaded, for the badge on series cards
    private val sharedDownloadedSeriesCounts by lazy {
        dependencies.offlineDependencies?.let { offline ->
            DownloadedSeriesCounts(
                downloadEvents = offline.bookDownloadEvents,
                offlineEvents = offline.komgaEvents,
                libraryRepository = offline.repositories.libraryRepository,
                bookRepository = offline.repositories.bookRepository,
                scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            )
        }
    }

    fun getDownloadedSeriesCounts(): DownloadedSeriesCounts? = sharedDownloadedSeriesCounts

    /** fork: queued downloads and the Wi-Fi only setting, for the "waiting for Wi-Fi" notice (null: no downloads) */
    fun getWifiOnlyNoticeSources(): Pair<SharedFlow<DownloadEvent>, Flow<Boolean>>? =
        dependencies.offlineDependencies?.let {
            it.bookDownloadEvents to it.repositories.offlineSettingsRepository.getWifiOnlyDownloads()
        }

    // app-wide: moving downloads to a new storage location keeps going when Settings is left
    private val sharedDownloadsMover by lazy {
        dependencies.offlineDependencies?.let { offline ->
            DownloadsMover(
                libraryRepository = offline.repositories.libraryRepository,
                seriesRepository = offline.repositories.seriesRepository,
                bookRepository = offline.repositories.bookRepository,
                mediaServerRepository = offline.repositories.mediaServerRepository,
                scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
                onMoved = { bookId -> offline.downloadSidecars?.writeBook(bookId) },
            )
        }
    }

    private val sharedKeepNextDownloader by lazy {
        dependencies.offlineDependencies?.let { offline ->
            KeepNextDownloader(
                settings = offline.repositories.offlineSettingsRepository,
                bookApi = komgaApi.bookApi,
                taskEmitter = offline.taskEmitter,
                downloadEvents = offline.bookDownloadEvents,
                komgaEvents = dependencies.komgaEvents.events,
                dataSource = dependencies.komgaApi,
                isOnline = {
                    !dependencies.isOffline.value && !dependencies.serverDownFallback.value &&
                            dependencies.komgaSharedState.authenticatedUser.value != null
                },
                scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            )
        }
    }

    fun getKeepNextDownloader(): KeepNextDownloader? = sharedKeepNextDownloader

    fun getStorageViewModel(): StorageViewModel {
        val offline = checkNotNull(dependencies.offlineDependencies)
        return StorageViewModel(
            libraryRepository = offline.repositories.libraryRepository,
            seriesRepository = offline.repositories.seriesRepository,
            bookRepository = offline.repositories.bookRepository,
            bookApi = komgaApi.bookApi,
            taskEmitter = offline.taskEmitter,
            notifications = dependencies.appNotifications,
        )
    }

    fun getServerHeartbeatState(): ServerHeartbeatState? {
        val heartbeat = dependencies.serverHeartbeat ?: return null
        val offlineRepositories = dependencies.offlineDependencies?.repositories ?: return null
        return ServerHeartbeatState(
            heartbeat = heartbeat,
            settingsRepository = appRepositories.settingsRepository,
            offlineSettingsRepository = offlineRepositories.offlineSettingsRepository,
            offlineUserRepository = offlineRepositories.userRepository,
            offlineServerRepository = offlineRepositories.mediaServerRepository,
            authState = dependencies.komgaSharedState,
            notifications = dependencies.appNotifications,
            bookApi = komgaApi.bookApi,
            connections = dependencies.offlineDependencies?.serverConnections,
        )
    }

    fun getLibraryEditDialogViewModel(library: KomgaLibrary?, serverUrl: String?, onDismissRequest: () -> Unit) =
        LibraryEditDialogViewModel(
            library = library,
            onDialogDismiss = onDismissRequest,
            libraryApi = apiOf(serverUrl).libraryApi,
            appNotifications = dependencies.appNotifications,
        )

    fun getSeriesEditDialogViewModel(series: KomeliaSeries, onDismissRequest: () -> Unit) =
        SeriesEditDialogViewModel(
            series = series,
            onDialogDismiss = onDismissRequest,
            seriesApi = komgaApi.seriesApi,
            referentialApi = komgaApi.referentialApi,
            notifications = dependencies.appNotifications,
            cardWidth = getGridCardWidth(),
            local = isLocal(series.libraryId),
        )

    /** fork: whether a library is local (a folder on this device) */
    private fun isLocal(libraryId: KomgaLibraryId): Boolean =
        libraryId in (dependencies.offlineDependencies?.localLibraries?.libraryIds?.value ?: emptySet())

    fun getSeriesBulkEditDialogViewModel(series: List<KomeliaSeries>, onDismissRequest: () -> Unit) =
        SeriesBulkEditDialogViewModel(
            series = series,
            onDialogDismiss = onDismissRequest,
            seriesApi = komgaApi.seriesApi,
            referentialApi = komgaApi.referentialApi,
            notifications = dependencies.appNotifications,
        )

    fun getBookEditDialogViewModel(book: KomeliaBook, onDismissRequest: () -> Unit) =
        BookEditDialogViewModel(
            book = book,
            onDialogDismiss = onDismissRequest,
            bookApi = komgaApi.bookApi,
            referentialApi = komgaApi.referentialApi,
            notifications = dependencies.appNotifications,
            cardWidth = getGridCardWidth(),
            local = isLocal(book.libraryId),
        )

    fun getOneshotEditDialogViewModel(
        seriesId: KomgaSeriesId,
        series: KomeliaSeries?,
        book: KomeliaBook?,
        onDismissRequest: () -> Unit
    ) = OneshotEditDialogViewModel(
        seriesId = seriesId,
        series = series,
        book = book,
        onDialogDismiss = onDismissRequest,
        bookApi = komgaApi.bookApi,
        seriesApi = komgaApi.seriesApi,
        referentialApi = komgaApi.referentialApi,
        notifications = dependencies.appNotifications,
        cardWidth = getGridCardWidth(),
    )

    fun getBookBulkEditDialogViewModel(books: List<KomeliaBook>, onDismissRequest: () -> Unit) =
        BookBulkEditDialogViewModel(
            books = books,
            onDialogDismiss = onDismissRequest,
            bookApi = komgaApi.bookApi,
            referentialApi = komgaApi.referentialApi,
            notifications = dependencies.appNotifications,
        )

    fun getCollectionEditDialogViewModel(
        collection: KomgaCollection,
        onDismissRequest: () -> Unit
    ) = CollectionEditDialogViewModel(
        collection = collection,
        onDialogDismiss = onDismissRequest,
        collectionApi = komgaApi.collectionsApi,
        notifications = dependencies.appNotifications,
        cardWidth = getGridCardWidth(),
    )

    fun getReadListEditDialogViewModel(readList: KomgaReadList, onDismissRequest: () -> Unit) =
        ReadListEditDialogViewModel(
            readList = readList,
            onDialogDismiss = onDismissRequest,
            readListApi = komgaApi.readListApi,
            notifications = dependencies.appNotifications,
            cardWidth = getGridCardWidth(),
        )

    fun getAddToCollectionDialogViewModel(series: List<KomeliaSeries>, onDismissRequest: () -> Unit) =
        AddToCollectionDialogViewModel(
            series = series,
            onDismissRequest = onDismissRequest,
            collectionApi = komgaApi.collectionsApi,
            appNotifications = dependencies.appNotifications,
        )

    fun getAddToReadListDialogViewModel(books: List<KomeliaBook>, onDismissRequest: () -> Unit) =
        AddToReadListDialogViewModel(
            books = books,
            onDismissRequest = onDismissRequest,
            readListApi = komgaApi.readListApi,
            appNotifications = dependencies.appNotifications,
        )

    fun getFileBrowserDialogViewModel(serverUrl: String?) =
        FileBrowserDialogViewModel(apiOf(serverUrl).fileSystemApi, dependencies.appNotifications)


    fun getSearchViewModel() = SearchViewModel(
        seriesApi = komgaApi.seriesApi,
        bookApi = komgaApi.bookApi,
        appNotifications = dependencies.appNotifications,
        libraries = dependencies.komgaSharedState.libraries,
        settingsRepository = appRepositories.settingsRepository,
    )


    /** fork (several servers, step 6): the account on the server at [serverUrl] (null: the one shown) */
    fun getAccountViewModel(serverUrl: String? = null): AccountSettingsViewModel {
        val user = connectionOf(serverUrl)?.user?.value ?: dependencies.komgaSharedState.authenticatedUser.value
        return AccountSettingsViewModel(requireNotNull(user))
    }

    /** The connection of a server that isn't the one shown; null for that one. */
    private fun connectionOf(serverUrl: String?): ServerConnection? = serverUrl
        ?.let { dependencies.offlineDependencies?.serverConnections?.all?.value?.get(it) }
        ?.takeUnless { it.isShown }

    private fun userApiOf(serverUrl: String?): KomgaUserApi =
        connectionOf(serverUrl)?.let { RemoteUserApi(it.clients.userClient()) } ?: komgaApi.userApi

    fun getAuthenticationActivityViewModel(
        forMe: Boolean,
        serverUrl: String? = null,
    ): AuthenticationActivityViewModel {
        return AuthenticationActivityViewModel(
            forMe,
            userApiOf(serverUrl),
            dependencies.appNotifications
        )
    }

    /** fork (several servers, step 7): the servers signed in to, and the addresses of those you're an admin on */
    fun getSignedInServers(): Flow<List<OfflineMediaServer>> =
        (dependencies.offlineDependencies?.savedServers?.all ?: flowOf(emptyList()))
            .map { all -> all.filter { it.signedIn } }

    fun getAdminServers(): Flow<Set<String>> =
        dependencies.offlineDependencies?.serverConnections?.accounts
            ?.map { all -> all.filterValues { it.roleAdmin() }.keys } ?: flowOf(emptySet())

    /** The API of the server at [url]; the app's own for the one shown (or none given). */
    private fun apiOf(url: String?): KomgaApi = url?.let { dependencies.apiOfServer(it) } ?: komgaApi

    fun getUsersViewModel(serverUrl: String?): UsersViewModel {
        val user = connectionOf(serverUrl)?.user?.value ?: dependencies.komgaSharedState.authenticatedUser.value
        return UsersViewModel(dependencies.appNotifications, apiOf(serverUrl).userApi, requireNotNull(user))
    }

    fun getPasswordChangeDialogViewModel(user: KomgaUser?, serverUrl: String? = null) = PasswordChangeDialogViewModel(
        dependencies.appNotifications,
        userApiOf(serverUrl),
        user
    )

    fun getUserAddDialogViewModel(serverUrl: String?): UserAddDialogViewModel {
        return UserAddDialogViewModel(
            appNotifications = dependencies.appNotifications,
            userApi = apiOf(serverUrl).userApi
        )
    }

    fun getUserEditDialogViewModel(user: KomgaUser, serverUrl: String?): UserEditDialogViewModel {
        return UserEditDialogViewModel(
            dependencies.appNotifications,
            user,
            if (serverUrl == null) serverLibraries.shown
            else serverLibraries.byServer.map { it[serverUrl].orEmpty() },
            apiOf(serverUrl).userApi
        )
    }

    /** fork (several servers): one server's libraries out of the app's whole list */
    private val serverLibraries by lazy {
        ServerLibraries(
            allLibraries = dependencies.komgaSharedState.allLibraries,
            localIds = dependencies.offlineDependencies?.localLibraries?.libraryIds,
            owners = dependencies.offlineDependencies?.itemOwners,
            savedServers = dependencies.offlineDependencies?.savedServers?.all,
            shownUrl = dependencies.komgaSharedState.serverUrl,
        )
    }

    fun getServerSettingsViewModel(serverUrl: String?): ServerSettingsViewModel {
        val api = apiOf(serverUrl)
        return ServerSettingsViewModel(
            appNotifications = dependencies.appNotifications,
            settingsApi = api.settingsApi,
            bookApi = api.bookApi,
            libraryApi = api.libraryApi,
            libraries = { if (serverUrl == null) serverLibraries.ofShown() else serverLibraries.of(serverUrl) },
            taskApi = api.tasksApi,
            actuatorApi = api.actuatorApi
        )
    }

    fun getAnnouncementsViewModel(serverUrl: String?): AnnouncementsViewModel {
        return AnnouncementsViewModel(dependencies.appNotifications, apiOf(serverUrl).announcementsApi)
    }

    fun getAccountsLibrariesViewModel() = AccountsLibrariesViewModel(
        serverLibraries = serverLibraries,
        settingsRepository = appRepositories.settingsRepository,
        libraryApi = komgaApi.libraryApi,
        seriesApi = komgaApi.seriesApi,
        bookApi = komgaApi.bookApi,
        notifications = dependencies.appNotifications,
        taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        connections = dependencies.offlineDependencies?.serverConnections,
        heartbeat = dependencies.serverHeartbeat,
        bookApiOf = { url -> apiOf(url).bookApi },
    )

    fun getLocalLibrariesViewModel(): LocalLibrariesViewModel {
        val offline = checkNotNull(dependencies.offlineDependencies) { "Local libraries need offline storage" }
        return LocalLibrariesViewModel(
            libraries = checkNotNull(offline.localLibraries),
            events = offline.komgaEvents,
            notifications = dependencies.appNotifications,
        )
    }

    fun getSettingsNavigationViewModel(rootNavigator: Navigator): SettingsNavigationViewModel {
        return SettingsNavigationViewModel(
            rootNavigator = rootNavigator,
            appNotifications = dependencies.appNotifications,
            userApi = komgaApi.userApi,
            komgaSharedState = dependencies.komgaSharedState,
            forgetSignIn = dependencies.forgetSignIn,
            offlineSettingsRepository = dependencies.offlineDependencies?.repositories?.offlineSettingsRepository,
            isOffline = dependencies.isOffline,
            currentServerUrl = appRepositories.settingsRepository.getServerUrl(),
            bookApi = komgaApi.bookApi,
            seriesApi = komgaApi.seriesApi,
            komfEnabled = appRepositories.komfSettingsRepository.getKomfEnabled(),
            platformType = platformType,
            user = dependencies.komgaSharedState.authenticatedUser,
            settingsRepository = appRepositories.settingsRepository,
            localLibraries = dependencies.offlineDependencies?.localLibraries,
            savedServers = dependencies.offlineDependencies?.savedServers,
            switchServer = dependencies.switchServer,
            settingsReset = SettingsReset(
                settings = appRepositories.settingsRepository,
                imageReader = appRepositories.imageReaderSettingsRepository,
                epubReader = appRepositories.epubReaderSettingsRepository,
                homeFilters = appRepositories.homeScreenFilterRepository,
                offline = dependencies.offlineDependencies?.repositories?.offlineSettingsRepository,
            ),
        )
    }

    fun getAppearanceViewModel(): AppSettingsViewModel {
        return AppSettingsViewModel(appRepositories.settingsRepository, komgaApi.bookApi, komgaApi.seriesApi)
    }

    fun getCollectionViewModel(collectionId: KomgaCollectionId): CollectionViewModel {
        return CollectionViewModel(
            collectionId = collectionId,
            collectionApi = komgaApi.collectionsApi,
            notifications = dependencies.appNotifications,
            seriesApi = komgaApi.seriesApi,
            komgaEvents = dependencies.komgaEvents.events,
            cardWidthFlow = getGridCardWidth(),
            taskEmitter = dependencies.offlineDependencies?.taskEmitter
        )
    }

    fun getReadListViewModel(readListId: KomgaReadListId): ReadListViewModel {
        return ReadListViewModel(
            readListId = readListId,
            readListApi = komgaApi.readListApi,
            bookApi = komgaApi.bookApi,
            taskEmitter = dependencies.offlineDependencies?.taskEmitter,
            notifications = dependencies.appNotifications,
            komgaEvents = dependencies.komgaEvents.events,
            cardWidthFlow = getGridCardWidth()
        )
    }

    fun getMediaAnalysisViewModel(serverUrl: String?): MediaAnalysisViewModel {
        return MediaAnalysisViewModel(
            bookApi = apiOf(serverUrl).bookApi,
            appNotifications = dependencies.appNotifications,
        )
    }

    fun getKomfSettingsViewModel(
        enableKavita: Boolean,
        integrationToggleEnabled: Boolean,
    ): KomfSettingsViewModel {
        return KomfSettingsViewModel(
            komfConfigClient = dependencies.komfClientFactory.configClient(),
            komgaMediaServerClient = dependencies.komfClientFactory.mediaServerClient(KOMGA),
            kavitaMediaServerClient = if (enableKavita) dependencies.komfClientFactory.mediaServerClient(KAVITA)
                else null,
            appNotifications = dependencies.appNotifications,
            settingsRepository = appRepositories.komfSettingsRepository,
            integrationToggleEnabled = integrationToggleEnabled,
            komfSharedState = komfSharedState,
        )
    }

    fun getKomfNotificationViewModel(): KomfNotificationSettingsViewModel {
        return KomfNotificationSettingsViewModel(
            komfConfigClient = dependencies.komfClientFactory.configClient(),
            komfNotificationClient = dependencies.komfClientFactory.notificationClient(),
            appNotifications = dependencies.appNotifications,
            komfConfig = komfSharedState
        )
    }

    fun getKomfProcessingViewModel(serverType: MediaServer): KomfProcessingSettingsViewModel {
        return KomfProcessingSettingsViewModel(
            komfConfigClient = dependencies.komfClientFactory.configClient(),
            appNotifications = dependencies.appNotifications,
            serverType = serverType,
            komfSharedState = komfSharedState
        )
    }

    fun getKomfProvidersViewModel(): KomfProvidersSettingsViewModel {
        return KomfProvidersSettingsViewModel(
            komfConfigClient = dependencies.komfClientFactory.configClient(),
            appNotifications = dependencies.appNotifications,
            komfSharedState = komfSharedState
        )
    }

    fun getKomfJobsViewModel(): KomfJobsViewModel {
        return KomfJobsViewModel(
            jobClient = dependencies.komfClientFactory.jobClient(),
            seriesApi = komgaApi.seriesApi,
            appNotifications = dependencies.appNotifications
        )
    }

    fun getKomfMangaBakaSettingsViewModel(): KomfMangaBakaSettingsViewModel {
        return KomfMangaBakaSettingsViewModel(
            settingsRepository = dependencies.appRepositories.komfSettingsRepository,
            configClient = dependencies.komfClientFactory.configClient(),
            appNotifications = dependencies.appNotifications,
            komfSharedState = komfSharedState
        )
    }

    fun getKomfIdentifyDialogViewModel(
        series: KomeliaSeries,
        onDismissRequest: () -> Unit
    ): KomfIdentifyDialogViewModel {
        return KomfIdentifyDialogViewModel(
            seriesId = KomfServerSeriesId(series.id.value),
            libraryId = KomfServerLibraryId(series.libraryId.value),
            seriesName = series.metadata.title,
            komfConfig = komfSharedState,
            komfMetadataClient = dependencies.komfClientFactory.metadataClient(KOMGA),
            komfJobClient = dependencies.komfClientFactory.jobClient(),
            appNotifications = dependencies.appNotifications,
            onDismiss = onDismissRequest,
        )
    }

    fun getKomfResetMetadataDialogViewModel(
        onDismissRequest: () -> Unit
    ): KomfResetMetadataDialogViewModel {
        return KomfResetMetadataDialogViewModel(
            komfMetadataClient = dependencies.komfClientFactory.metadataClient(KOMGA),
            appNotifications = dependencies.appNotifications,
            onDismiss = onDismissRequest,
        )
    }

    fun getKomfLibraryIdentifyViewModel(
        library: KomgaLibrary
    ): KomfLibraryIdentifyViewmodel {
        return KomfLibraryIdentifyViewmodel(
            libraryId = KomfServerLibraryId(library.id.value),
            komfMetadataClient = dependencies.komfClientFactory.metadataClient(KOMGA),
            appNotifications = dependencies.appNotifications,
        )
    }

    fun getKomfMangaBakaLinkDialogViewModel(
        series: KomeliaSeries,
        onDismissRequest: () -> Unit
    ): KomfMangaBakaLinkViewModel {
        return KomfMangaBakaLinkViewModel(
            series = series,
            mangaBakaClient = dependencies.komfClientFactory.mangaBaka(),
            appNotifications = dependencies.appNotifications,
            appEvents = dependencies.komgaEvents,
            onDismiss = onDismissRequest
        )
    }

    fun getKomfMangaBakaUnlinkDialogViewModel(
        series: KomeliaSeries,
        onDismissRequest: () -> Unit
    ): KomfMangaBakaUnlinkViewModel {
        return KomfMangaBakaUnlinkViewModel(
            series = series,
            mangaBakaClient = dependencies.komfClientFactory.mangaBaka(),
            appNotifications = dependencies.appNotifications,
            appEvents = dependencies.komgaEvents,
            onDismiss = onDismissRequest
        )
    }

    fun getEpubReaderViewModel(
        bookId: KomgaBookId,
        bookSiblingsContext: BookSiblingsContext,
        book: KomeliaBook? = null,
        markReadProgress: Boolean = true
    ): EpubReaderViewModel {
        return EpubReaderViewModel(
            bookId = bookId,
            book = book,
            markReadProgress = markReadProgress,
            bookApi = komgaApi.bookApi,
            seriesApi = komgaApi.seriesApi,
            readListApi = komgaApi.readListApi,
            settingsRepository = appRepositories.settingsRepository,
            epubSettingsRepository = appRepositories.epubReaderSettingsRepository,
            fontsRepository = appRepositories.fontsRepository,
            notifications = dependencies.appNotifications,
            windowState = dependencies.windowState,
            platformType = platformType,
            bookSiblingsContext = bookSiblingsContext,
            serverUrl = serverUrlOf(bookId),
        )
    }

    /** fork (several servers): the address of the server a book is on; the one shown when that isn't known. */
    private fun serverUrlOf(bookId: KomgaBookId): Flow<String> = flow {
        val owner = dependencies.offlineDependencies?.itemOwners?.ofBook(bookId)
        emit(owner?.url ?: appRepositories.settingsRepository.getServerUrl().first())
    }

    fun getEpubReaderSettingsViewModel(): EpubReaderSettingsViewModel {
        return EpubReaderSettingsViewModel(appRepositories.epubReaderSettingsRepository)
    }

    fun getCurvesViewModel(
        bookId: KomgaBookId,
        pageNumber: Int,
    ): ColorCorrectionViewModel {
        return ColorCorrectionViewModel(
            bookColorCorrectionRepository = appRepositories.bookColorCorrectionRepository,
            curvePresetRepository = appRepositories.colorCurvesPresetsRepository,
            levelsPresetRepository = appRepositories.colorLevelsPresetRepository,
            imageLoader = dependencies.bookImageLoader,
            appNotifications = dependencies.appNotifications,
            bookId = bookId,
            pageNumber = pageNumber,
        )
    }

    fun getSeriesBulkActions() = SeriesBulkActions(
        seriesApi = komgaApi.seriesApi,
        komfClient = dependencies.komfClientFactory.metadataClient(KOMGA),
        taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        notifications = dependencies.appNotifications,
    )

    fun getCollectionBulkActions() = CollectionBulkActions(
        komgaApi.collectionsApi,
        dependencies.appNotifications,
    )

    fun getBookBulkActions() = BookBulkActions(
        bookApi = komgaApi.bookApi,
        taskEmitter = dependencies.offlineDependencies?.taskEmitter,
        notifications = dependencies.appNotifications
    )

    fun getReadListBulkActions() = ReadListBulkActions(
        komgaApi.readListApi,
        dependencies.appNotifications,
    )

    fun getImageReaderSettingsViewModel(): ImageReaderSettingsViewModel {
        return ImageReaderSettingsViewModel(
            settingsRepository = appRepositories.imageReaderSettingsRepository,
            appNotifications = dependencies.appNotifications,

            onnxRuntime = dependencies.onnxRuntime,
            upscaler = dependencies.upscaler,
            panelDetector = dependencies.panelDetector,
            onnxRuntimeInstaller = dependencies.onnxRuntimeInstaller,
            onnxModelDownloader = dependencies.onnxModelDownloader,

            coilMemoryCache = dependencies.coilImageLoader.memoryCache,
            readerDiskCache = dependencies.bookImageLoader.diskCache,
        )
    }

    fun getFindDetailsSheetViewModel(
        series: snd.komelia.komga.api.model.KomeliaSeries,
        scope: kotlinx.coroutines.CoroutineScope,
    ) = snd.komelia.ui.settings.finddetails.FindDetailsSheetViewModel(
        findDetails = checkNotNull(dependencies.findDetails),
        bookApi = komgaApi.bookApi,
        seriesApi = komgaApi.seriesApi,
        localDetails = dependencies.offlineDependencies?.localSeriesDetails,
        komgaDetails = appRepositories.findDetailsCopiesRepository?.let { copies ->
            snd.komelia.finder.KomgaSeriesDetails(
                seriesApi = komgaApi.seriesApi,
                bookApi = komgaApi.bookApi,
                copies = copies,
                server = { appRepositories.settingsRepository.getServerUrl().first() },
            )
        },
        komgaBlock = findDetailsKomgaBlock(scope, series.libraryId),
        initial = series,
        scope = scope,
        onCoverChanged = {
            dependencies.komgaEvents.emitEvent(
                snd.komga.client.sse.KomgaEvent.ThumbnailSeriesAdded(seriesId = series.id, selected = true)
            )
        },
        books = bookDetailsSaver(),
    )

    /** Saves and puts back books' details; their undo copies sit next to local books, or in the app for Komga's. */
    private fun bookDetailsSaver(): snd.komelia.finder.BookDetailsSaver? {
        val copies = appRepositories.findDetailsCopiesRepository ?: return null
        val offline = dependencies.offlineDependencies
        val komgaStore = snd.komelia.finder.KomgaBookCopyStore(
            copies, server = { appRepositories.settingsRepository.getServerUrl().first() },
        )
        return snd.komelia.finder.BookDetailsSaver(komgaApi.bookApi, storeFor = { id ->
            val local = offline?.localSeriesDetails?.isLocal(id) == true
            if (local) checkNotNull(offline?.localBookCopies) else komgaStore
        })
    }

    /** Why a Komga series or book can't be saved right now: Komga is written on the server, by an admin. */
    private fun findDetailsKomgaBlock(
        scope: kotlinx.coroutines.CoroutineScope,
        libraryId: KomgaLibraryId? = null,
    ) = kotlinx.coroutines.flow.combine(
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
    }.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    /** Find details for many series at once: one run for the whole app, kept as long as it lives. */
    private val findDetailsRun: snd.komelia.ui.settings.finddetails.FindDetailsRun? by lazy {
        val findDetails = dependencies.findDetails ?: return@lazy null
        snd.komelia.ui.settings.finddetails.FindDetailsRun(
            search = { id ->
                val series = komgaApi.seriesApi.getOneSeries(id)
                findDetails.search.search(
                    snd.komelia.ui.settings.finddetails.seriesCluesOf(series, komgaApi.bookApi), null,
                )
            },
            comicVineWait = { findDetails.comicVineUsage().nextFreeIn },
            copies = appRepositories.findDetailsCopiesRepository,
            server = { appRepositories.settingsRepository.getServerUrl().first() },
            scope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
            severalEntries = { id ->
                val titles = komgaApi.bookApi.getBookList(
                    snd.komga.client.search.allOfBooks { seriesId { isEqualTo(id) } },
                    pageRequest = snd.komga.client.common.KomgaPageRequest(size = 1000),
                ).content.map { it.metadata.title }
                snd.komelia.finder.OwnEntryMatching.looksLikeSeveralEntries(titles)
            },
        )
    }
    private val findDetailsRunBlock by lazy { findDetailsKomgaBlock(settingsScope) }

    fun getFindDetailsRunViewModel(
        scope: kotlinx.coroutines.CoroutineScope,
    ): snd.komelia.ui.settings.finddetails.FindDetailsRunViewModel? {
        val run = findDetailsRun ?: return null
        val findDetails = dependencies.findDetails ?: return null
        val copies = appRepositories.findDetailsCopiesRepository ?: return null
        val offline = dependencies.offlineDependencies
        val server: suspend () -> String = { appRepositories.settingsRepository.getServerUrl().first() }
        val komgaSaver = snd.komelia.finder.KomgaSeriesDetails(
            seriesApi = komgaApi.seriesApi, bookApi = komgaApi.bookApi, copies = copies, server = server,
        )
        val komgaBooks = snd.komelia.finder.KomgaBookCopyStore(copies, server)
        return snd.komelia.ui.settings.finddetails.FindDetailsRunViewModel(
            run = run,
            findDetails = findDetails,
            seriesApi = komgaApi.seriesApi,
            bookApi = komgaApi.bookApi,
            saverFor = { id ->
                val local = offline?.localSeriesDetails?.takeIf { it.isLocal(id) }
                when {
                    local != null -> local
                    findDetailsRunBlock.value != null -> null
                    else -> komgaSaver
                }
            },
            bookSaver = snd.komelia.finder.BookDetailsSaver(komgaApi.bookApi, storeFor = { id ->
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
    fun findDetailsReady(): kotlinx.coroutines.flow.Flow<Boolean> =
        dependencies.findDetails?.ready ?: kotlinx.coroutines.flow.flowOf(false)

    fun findDetailsEnabled(): kotlinx.coroutines.flow.Flow<Boolean> =
        dependencies.findDetails?.enabled ?: kotlinx.coroutines.flow.flowOf(false)

    /**
     * Find details for one [book], from its own menu: the series' ComicVine link (saved by a Find details save on
     * the series) gives the entry its books are matched in. Null when the series has none (find details for the
     * series first) or the source can't be reached.
     */
    suspend fun getFindDetailsBookViewModel(
        book: snd.komelia.komga.api.model.KomeliaBook,
        scope: kotlinx.coroutines.CoroutineScope,
    ): snd.komelia.ui.settings.finddetails.FindDetailsBooksViewModel? {
        val findDetails = dependencies.findDetails ?: return null
        val series = runCatching { komgaApi.seriesApi.getOneSeries(book.seriesId) }.getOrNull() ?: return null
        val ref = series.metadata.links.firstNotNullOfOrNull { link ->
            snd.komelia.finder.SourceLinks.parse(link.url)
                ?.takeIf {
                    findDetails.finder.knowsBooks(it.source) && it.kind == snd.komelia.finder.SourceRef.Kind.SERIES
                }
        } ?: return null
        val match = (findDetails.finder.lookUp(ref) as? snd.komelia.finder.SourceResult.Found)?.series?.firstOrNull()
            ?: return null
        val local = dependencies.offlineDependencies?.localSeriesDetails?.isLocal(series.id) == true
        val block: kotlinx.coroutines.flow.StateFlow<FindDetailsBlock?> =
            if (local) kotlinx.coroutines.flow.MutableStateFlow(null)
            else findDetailsKomgaBlock(scope, series.libraryId)
        return getFindDetailsBooksViewModel(series.id, series.libraryId, match, block, scope, onlyBook = book.id)
    }

    /**
     * A book's own Find details when its series has no ComicVine link: it searches for its own entry (an event
     * collected as one series is several entries). Null without Find details or a place for undo copies.
     */
    suspend fun getFindDetailsBookSearch(
        book: snd.komelia.komga.api.model.KomeliaBook,
        scope: kotlinx.coroutines.CoroutineScope,
    ): snd.komelia.ui.settings.finddetails.FindDetailsBookSearch? {
        val findDetails = dependencies.findDetails ?: return null
        if (appRepositories.findDetailsCopiesRepository == null) return null
        val series = runCatching { komgaApi.seriesApi.getOneSeries(book.seriesId) }.getOrNull() ?: return null
        val local = dependencies.offlineDependencies?.localSeriesDetails?.isLocal(series.id) == true
        val block: kotlinx.coroutines.flow.StateFlow<FindDetailsBlock?> =
            if (local) kotlinx.coroutines.flow.MutableStateFlow(null)
            else findDetailsKomgaBlock(scope, series.libraryId)
        return snd.komelia.ui.settings.finddetails.FindDetailsBookSearch(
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
        seriesId: snd.komga.client.series.KomgaSeriesId,
        libraryId: snd.komga.client.library.KomgaLibraryId,
        /** Null: each book looks for its own entry (an event collected as one series). */
        match: snd.komelia.finder.SourceSeries?,
        saveBlock: kotlinx.coroutines.flow.StateFlow<FindDetailsBlock?>,
        scope: kotlinx.coroutines.CoroutineScope,
        onlyBook: snd.komga.client.book.KomgaBookId? = null,
        ownEntryNumber: String? = null,
    ): snd.komelia.ui.settings.finddetails.FindDetailsBooksViewModel? {
        val saver = bookDetailsSaver() ?: return null
        return snd.komelia.ui.settings.finddetails.FindDetailsBooksViewModel(
            findDetails = checkNotNull(dependencies.findDetails),
            bookApi = komgaApi.bookApi,
            saver = saver,
            seriesId = seriesId,
            match = match,
            saveBlock = saveBlock,
            scope = scope,
            onlyBook = onlyBook,
            ownEntryNumber = ownEntryNumber,
            onCoversChanged = {
                dependencies.komgaEvents.emitEvent(
                    snd.komga.client.sse.KomgaEvent.SeriesChanged(seriesId = seriesId, libraryId = libraryId),
                )
            },
        )
    }

    fun getFindDetailsSettingsViewModel() =
        snd.komelia.ui.settings.finddetails.FindDetailsSettingsViewModel(checkNotNull(dependencies.findDetails))

    fun getOfflineModeSettingsViewModel(): OfflineSettingsViewModel {
        val offlineDependencies = checkNotNull(dependencies.offlineDependencies)
        return OfflineSettingsViewModel(
            authState = dependencies.komgaSharedState,
            appNotifications = dependencies.appNotifications,
            offlineSettingsRepository = offlineDependencies.repositories.offlineSettingsRepository,
            userRepository = offlineDependencies.repositories.userRepository,
            serverRepository = offlineDependencies.repositories.mediaServerRepository,
            logJournalRepository = offlineDependencies.repositories.logJournalRepository,
            serverDeleteAction = offlineDependencies.actions.get(),
            userDeleteAction = offlineDependencies.actions.get(),
            platformContext = dependencies.coilContext,

            taskEmitter = offlineDependencies.taskEmitter,
            downloadEvents = offlineDependencies.bookDownloadEvents,
            downloadsMover = checkNotNull(sharedDownloadsMover),
            komgaCopyDropAction = offlineDependencies.actions.get(),
            komgaCopySync = offlineDependencies.komgaCopySync,
            makeKomgaCopies = { offlineDependencies.serverConnections?.makeCopies() },
            serverHeartbeat = dependencies.serverHeartbeat,
            settingsRepository = dependencies.appRepositories.settingsRepository,
        )
    }

    fun getOfflineLoginViewModel(): OfflineLoginViewModel {
        val offlineDependencies = checkNotNull(dependencies.offlineDependencies)
        return OfflineLoginViewModel(
            appNotifications = dependencies.appNotifications,
            offlineSettingsRepository = offlineDependencies.repositories.offlineSettingsRepository,
            userRepository = offlineDependencies.repositories.userRepository,
            serverRepository = offlineDependencies.repositories.mediaServerRepository,
            komgaAuthState = dependencies.komgaSharedState,
            offlineLibraries = offlineDependencies.offlineLibraries,
            serverDeleteAction = offlineDependencies.actions.get(),
            userDeleteAction = offlineDependencies.actions.get(),
        )
    }

    fun getLibraries(): StateFlow<List<KomgaLibrary>> = dependencies.komgaSharedState.libraries

    private fun getLibraryFlow(id: KomgaLibraryId?): Flow<KomgaLibrary?> {
        if (id == null) return flowOf(null)
        return dependencies.komgaSharedState.libraries.map { libraries -> libraries.firstOrNull { it.id == id } }
    }

    private fun getGridCardWidth(): Flow<Dp> {
        return appRepositories.settingsRepository.getCardWidth().map { it.dp }
    }
}
