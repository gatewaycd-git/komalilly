// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.ItemOwnerRepository
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.OfflineTogether
import snd.komelia.offline.server.ServerAccounts
import snd.komelia.offline.server.KomgaServerSync
import snd.komelia.offline.server.ServerConnections
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.ConnectionTimings
import snd.komelia.offline.server.ServerSignIn
import snd.komelia.offline.server.ServerEvent
import snd.komelia.offline.tasks.TaskFailure
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import snd.komelia.db.TransactionTemplate
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.api.OfflineActuatorApi
import snd.komelia.offline.api.OfflineAnnouncementsApi
import snd.komelia.offline.api.OfflineBookApi
import snd.komelia.offline.api.OfflineCollectionsApi
import snd.komelia.offline.api.OfflineFileSystemApi
import snd.komelia.offline.api.OfflineKomgaApi
import snd.komelia.offline.api.OfflineLibraryApi
import snd.komelia.offline.api.OfflineReadListApi
import snd.komelia.offline.api.OfflineReferentialApi
import snd.komelia.offline.api.OfflineSeriesApi
import snd.komelia.offline.api.OfflineSettingsApi
import snd.komelia.offline.api.OfflineTaskApi
import snd.komelia.offline.api.OfflineUserApi
import snd.komelia.offline.api.repository.OfflineBookDtoRepository
import snd.komelia.offline.api.repository.OfflineReferentialRepository
import snd.komelia.offline.api.repository.OfflineSeriesDtoRepository
import snd.komelia.offline.book.actions.BookAnalyzeAction
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.book.actions.BookDeleteFilesAction
import snd.komelia.offline.book.actions.BookDeleteManyAction
import snd.komelia.offline.book.actions.BookKomgaImportAction
import snd.komelia.offline.book.actions.BookMarkRemoteDeletedAction
import snd.komelia.offline.book.actions.BookMetadataRefreshAction
import snd.komelia.offline.book.actions.BookMetadataUpdateAction
import snd.komelia.offline.book.actions.BookThumbnailDeleteAction
import snd.komelia.offline.book.actions.BookThumbnailSelectAction
import snd.komelia.offline.book.actions.BookThumbnailUploadAction
import snd.komelia.offline.book.repository.OfflineBookMetadataAggregationRepository
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.book.repository.OfflineThumbnailBookRepository
import snd.komelia.offline.library.actions.LibraryAddAction
import snd.komelia.offline.library.actions.LibraryAnalyzeAction
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.library.actions.LibraryEmptyTrashAction
import snd.komelia.offline.library.actions.LibraryKomgaImportAction
import snd.komelia.offline.library.actions.LibraryPatchAction
import snd.komelia.offline.library.actions.LibraryRefreshMetadataAction
import snd.komelia.offline.library.actions.LibraryScanAction
import snd.komelia.offline.library.repository.OfflineLibraryRepository
import snd.komelia.offline.media.repository.OfflineMediaRepository
import snd.komelia.offline.mediacontainer.BookContentExtractors
import snd.komelia.offline.mediacontainer.PdfExtractor
import snd.komelia.offline.mediacontainer.DivinaExtractor
import snd.komelia.offline.mediacontainer.EpubExtractor
import snd.komelia.offline.readprogress.OfflineReadProgressRepository
import snd.komelia.offline.readprogress.actions.ProgressCompleteForBookAction
import snd.komelia.offline.readprogress.actions.ProgressCompleteForSeriesAction
import snd.komelia.offline.readprogress.actions.ProgressDeleteForBookAction
import snd.komelia.offline.readprogress.actions.ProgressDeleteForSeriesAction
import snd.komelia.offline.readprogress.actions.ProgressMarkAction
import snd.komelia.offline.readprogress.actions.ProgressMarkProgressionAction
import snd.komelia.offline.series.actions.SeriesAddThumbnailAction
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komelia.offline.series.actions.SeriesAnalyzeAction
import snd.komelia.offline.series.actions.SeriesDeleteAction
import snd.komelia.offline.series.actions.SeriesDeleteManyAction
import snd.komelia.offline.series.actions.SeriesDeleteThumbnailAction
import snd.komelia.offline.series.actions.SeriesKomgaImportAction
import snd.komelia.offline.series.actions.SeriesRefreshMetadataAction
import snd.komelia.offline.series.actions.SeriesSelectThumbnailAction
import snd.komelia.offline.series.actions.SeriesUpdateMetadataAction
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komelia.offline.server.actions.MediaServerDeleteAction
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.sync.BookDownloadService
import snd.komelia.offline.sync.PlatformDownloadManager
import snd.komelia.offline.sync.actions.SyncEntrySaveAction
import snd.komelia.offline.sync.actions.SyncReadProgressAction
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.tasks.TaskHandler
import snd.komelia.offline.tasks.TaskProcessor
import snd.komelia.offline.tasks.model.TaskAddedEvent
import snd.komelia.offline.tasks.repository.OfflineTasksRepository
import snd.komelia.offline.user.actions.UserDeleteAction
import snd.komelia.offline.user.actions.UserKomgaImportAction
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.local.LocalDevice
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.offline.local.LocalCoverMaker
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalFolderWatch
import snd.komelia.offline.local.LocalFolderWatch.Trouble.Kind
import snd.komelia.offline.sync.DownloadFiles
import snd.komelia.offline.sync.MissingDownloads
import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.opened.OpenedFiles
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.LocalFolderPages
import snd.komelia.offline.local.LocalSidecarSync
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.DownloadSidecarSync
import snd.komelia.offline.local.DownloadSidecarWriter
import snd.komelia.offline.local.LocalSidecarWriter
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.komgacopy.DownloadRemoveAction
import snd.komelia.offline.komgacopy.KomgaCopyDropAction
import snd.komelia.offline.server.ServerRemoval
import snd.komelia.offline.komgacopy.KomgaCopyStateRepository
import snd.komelia.offline.komgacopy.KomgaCopyRemoval
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komga.client.KomgaClientFactory
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId

data class OfflineRepositories(
    val mediaServerRepository: OfflineMediaServerRepository,
    val mediaRepository: OfflineMediaRepository,
    val bookRepository: OfflineBookRepository,
    val bookMetadataRepository: OfflineBookMetadataRepository,
    val bookMetadataAggregationRepository: OfflineBookMetadataAggregationRepository,
    val libraryRepository: OfflineLibraryRepository,
    val readProgressRepository: OfflineReadProgressRepository,
    val seriesMetadataRepository: OfflineSeriesMetadataRepository,
    val seriesRepository: OfflineSeriesRepository,
    val thumbnailBookRepository: OfflineThumbnailBookRepository,
    val thumbnailSeriesRepository: OfflineThumbnailSeriesRepository,
    val userRepository: OfflineUserRepository,
    val bookDtoRepository: OfflineBookDtoRepository,
    val referentialRepository: OfflineReferentialRepository,
    val seriesDtoRepository: OfflineSeriesDtoRepository,
    val logJournalRepository: LogJournalRepository,
    val transactionTemplate: TransactionTemplate,

    val tasksRepository: OfflineTasksRepository,
    val offlineSettingsRepository: OfflineSettingsRepository,
    val localLibraryRepository: LocalLibraryRepository,
    /** fork: how current the Komga copy is, per server */
    val komgaCopyStateRepository: KomgaCopyStateRepository,
    /** fork: which server an item belongs to */
    val itemOwnerRepository: ItemOwnerRepository,
)

// fork: only wires the offline parts together, one after another; its length is its list of parts
@Suppress("LargeClass")
abstract class OfflineModule(
    val repositories: OfflineRepositories,
    /** fork (several servers): the sign-in on the server shown, null while reading the device's data */
    val signIn: StateFlow<ServerSignIn?>,
    val onlineServerUrl: StateFlow<String>,
    val isOffline: StateFlow<Boolean>,
    val komgaClientFactory: KomgaClientFactory,
    /** fork (several servers): a client that only talks to the server at this address, with its own sign-in */
    private val clientsOf: (serverUrl: String) -> KomgaClientFactory,
    private val connectionTimings: ConnectionTimings = ConnectionTimings(),
) {
    private val moduleScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** fork: makes local books' covers; set by the app (it owns the image decoder) before [initDependencies]. */
    var localCoverMaker: LocalCoverMaker? = null

    /** fork: what opens protected CBRs; set by the app (it has the secrets) before [initDependencies]. */
    var archivePasswords: ArchivePasswords = ArchivePasswords()

    /** fork: the app is on screen (always, on desktop); set by the app before [initDependencies]. */
    var isVisible: Flow<Boolean> = flowOf(true)

    /** fork: keeps looking at the local libraries' folders (see [LocalFolderWatch]); tests look by themselves. */
    var watchesFolders: Boolean = true

    /** fork: closes the HTTP client's idle kept-alive connections; set by the app before [initDependencies]. */
    var dropIdleConnections: () -> Unit = {}

    /** fork: as in [ServerConnection], by the server's address; set by the app before [initDependencies]. */
    var canSignInOnPage: suspend (url: String) -> Boolean = { false }

    // wiring: one step per dependency, in the order they are needed; splitting it would only scatter the list
    @Suppress("LongMethod")
    fun initDependencies(): OfflineDependencies {

        val komgaEvents = MutableSharedFlow<KomgaEvent>(
            replay = 0,
            extraBufferCapacity = Int.MAX_VALUE,
            onBufferOverflow = BufferOverflow.SUSPEND
        )

        val offlineUserId: StateFlow<KomgaUserId> = repositories.offlineSettingsRepository.getUserId()
            .stateIn(moduleScope, SharingStarted.Eagerly, OfflineUser.ROOT)


        val taskAddedEventFlow = MutableSharedFlow<TaskAddedEvent>(0, Int.MAX_VALUE, BufferOverflow.SUSPEND)
        val taskEmitter = OfflineTaskEmitter(
            tasksRepository = repositories.tasksRepository,
            tasksFlow = taskAddedEventFlow,
            localLibraryRepository = repositories.localLibraryRepository,
        )
        val actions = createActions(
            isOffline = isOffline,
            downloadsDirectory = repositories.offlineSettingsRepository.getDownloadDirectory(),
            komgaEvents = komgaEvents,
            taskEmitter = taskEmitter,
        )
        // fork: the Komga copy (details of every Komga series and book), made on the first sync
        val komgaCopyRemoval = KomgaCopyRemoval(
            libraryRepository = repositories.libraryRepository,
            seriesRepository = repositories.seriesRepository,
            bookRepository = repositories.bookRepository,
            bookDelete = actions.get(),
            bookMarkDeleted = actions.get(),
            seriesDelete = actions.get(),
            libraryDelete = actions.get(),
        )
        // fork: Komga's live events, passed on by the app's connection to the server shown, keep its copy current
        val komgaServerEvents = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 1024)
        val savedServers = SavedServers(
            servers = repositories.mediaServerRepository,
            saveServer = actions.get(),
            scope = moduleScope,
            forget = { actions.get<KomgaCopyDropAction>().forgetAllButDownloads(it) },
        )
        val itemOwners = ItemOwners(
            repository = repositories.itemOwnerRepository,
            servers = savedServers.all,
            findServer = { repositories.mediaServerRepository.find(it) },
        )
        // fork (several servers, step 2): each signed-in server's own sync, Komga copy and live updates
        val serverConnections = ServerConnections(
            savedServers = savedServers.all,
            owners = itemOwners,
            shownUrl = onlineServerUrl,
            create = { url ->
                serverConnection(url, actions, komgaCopyRemoval, taskEmitter, komgaEvents, komgaServerEvents)
            },
            scope = moduleScope,
            workEnded = { url -> savedServers.forgetIfSignedOutSince(url, wasSignedIn = true) },
        )
        val serverAccounts = ServerAccounts(repositories, serverConnections)
        val downloadService = BookDownloadService(
            libraryDownloadPath = repositories.offlineSettingsRepository.getDownloadDirectory(),
            connectionOf = { serverConnections.ofBook(it) },
            saveUserAction = actions.get(),
            saveServerAction = actions.get(),
            libraryImportAction = actions.get(),
            offlineBookRepository = repositories.bookRepository,
            isSignedIn = savedServers::isSignedIn,
            signedOutMeanwhile = savedServers::forgetIfSignedOutSince,
        )

        val bookDownloadEvents: MutableSharedFlow<DownloadEvent> = MutableSharedFlow(
            replay = 0,
            extraBufferCapacity = 10_000,
            onBufferOverflow = BufferOverflow.SUSPEND
        )
        val downloadManager: PlatformDownloadManager = createPlatformDownloadManager(
            downloadService = downloadService,
            logJournalRepository = repositories.logJournalRepository,
            events = bookDownloadEvents
        )
        // fork: image-folder books in local libraries read their pages straight from the folder
        val fileService = BookContentExtractors(
            createDivinaExtractors() + LocalFolderPages(LocalFolderAccess()),
            createEpubExtractor(),
            createPdfExtractor(),
        )

        val offlineServerFlow = offlineUserId
            .map { repositories.mediaServerRepository.findByUserId(it) }
            .filterNotNull()
            .stateIn(moduleScope, SharingStarted.Eagerly, null)


        fun offlineApi(
            offlineUserId: StateFlow<KomgaUserId>,
            offlineServerFlow: StateFlow<OfflineMediaServer?>,
            downloadedOnly: Boolean = true,
            /**
             * fork: where the account is read when listing libraries (the flows follow a moment late); null for a
             * fixed account
             */
            currentAccount: (suspend () -> KomgaUserId)? = {
                repositories.offlineSettingsRepository.getUserId().first()
            },
        ) =
            OfflineKomgaApi(
            actuatorApi = OfflineActuatorApi(),
            announcementsApi = OfflineAnnouncementsApi(),
            bookApi = OfflineBookApi(
                mediaRepository = repositories.mediaRepository,
                komeliaBookRepository = repositories.bookDtoRepository,
                bookRepository = repositories.bookRepository,
                thumbnailBookRepository = repositories.thumbnailBookRepository,
                readProgressRepository = repositories.readProgressRepository,
                actions = actions,
                fileContentExtractors = fileService,
                offlineUserId = offlineUserId,
                downloadedOnly = downloadedOnly,
            ),
            collectionsApi = OfflineCollectionsApi(),
            fileSystemApi = OfflineFileSystemApi(),
            libraryApi = OfflineLibraryApi(
                libraryRepository = repositories.libraryRepository,
                mediaServer = offlineServerFlow,
                offlineUserId = offlineUserId,
                actions = actions,
                currentUserId = currentAccount,
                serverOf = if (currentAccount != null) {
                    { repositories.mediaServerRepository.findByUserId(it) }
                } else null,
            ),
            readListApi = OfflineReadListApi(),
            referentialApi = OfflineReferentialApi(
                referentialRepository = repositories.referentialRepository,
                offlineUserId = offlineUserId,
            ),
            seriesApi = OfflineSeriesApi(
                actions = actions,
                seriesDtoRepository = repositories.seriesDtoRepository,
                seriesThumbnailRepository = repositories.thumbnailSeriesRepository,
                seriesRepository = repositories.seriesRepository,
                libraryRepository = repositories.libraryRepository,
                bookRepository = repositories.bookRepository,
                thumbnailBookRepository = repositories.thumbnailBookRepository,
                offlineUserId = offlineUserId,
            ),
            settingsApi = OfflineSettingsApi(),
            tasksApi = OfflineTaskApi(),
            userApi = OfflineUserApi(
                offlineUserId = offlineUserId,
                userRepository = repositories.userRepository
            ),
            komgaEvents = komgaEvents,
        )

        val komgaApi = offlineApi(offlineUserId, offlineServerFlow)
        // fork: online "All libraries" with local libraries: the Komga copy and local libraries in one list, every
        // book included (all can be read: from Komga or from this device)
        // fork (several servers): read as the account signed in now, not the one last used offline (which can be
        // another server's after switching)
        // fork (several servers, step 4): and as the account on every other server signed in to, in one list
        val copyUserId: StateFlow<KomgaUserId> = combine(
            signIn, savedServers.all, serverConnections.users, onlineServerUrl,
        ) { signIn, _, _, shown -> signIn to shown }
            .map { (signIn, shown) -> serverAccounts.together(signIn, shown) }
            .stateIn(moduleScope, SharingStarted.Eagerly, OfflineUser.ROOT)
        val copyServerFlow = copyUserId
            .map { repositories.mediaServerRepository.findByUserId(it) }
            .filterNotNull()
            .stateIn(moduleScope, SharingStarted.Eagerly, null)
        val copyKomgaApi = offlineApi(
            copyUserId,
            copyServerFlow,
            downloadedOnly = false,
            currentAccount = { signIn.value?.user?.id ?: OfflineUser.ROOT },
        )
        // fork: the same data as this device's user: local libraries are read as it, whoever is signed in to Komga
        val localKomgaApi = offlineApi(
            MutableStateFlow(LocalDevice.USER_ID),
            MutableStateFlow(OfflineMediaServer(LocalDevice.SERVER_ID, LocalDevice.SERVER_URL)),
            currentAccount = null,
        )

        // fork (several servers): the device's data read as the account on one server, while that one doesn't answer
        val deviceApis = mutableMapOf<Pair<KomgaUserId, Boolean>, OfflineKomgaApi>()
        val deviceApisLock = Mutex()
        suspend fun deviceApiOf(serverUrl: String, downloadedOnly: Boolean): OfflineKomgaApi? {
            val server = repositories.mediaServerRepository.findByUrl(serverUrl) ?: return null
            val account = serverAccounts.on(server.id) ?: return null
            return deviceApisLock.withLock {
                deviceApis.getOrPut(account to downloadedOnly) {
                    offlineApi(
                        MutableStateFlow(account), MutableStateFlow(server),
                        downloadedOnly = downloadedOnly, currentAccount = null,
                    )
                }
            }
        }
        // fork (several servers): offline mode covers every server signed in to, not only the one used last
        val offlineTogether = OfflineTogether(
            servers = repositories.mediaServerRepository,
            offlineAccount = { repositories.offlineSettingsRepository.getUserId().first() },
            accountOn = { serverAccounts.on(it.id) },
        )
        val togetherKomgaApi = offlineApi(offlineTogether.accounts, offlineServerFlow)

        val taskHandler = TaskHandler(
            actions = actions,
            bookRepository = repositories.bookRepository,
            taskEmitter = taskEmitter,
            downloadManager = downloadManager,
            bookClientOf = { serverConnections.ofSeries(it).clients.bookClient() },
            localLibraryRepository = repositories.localLibraryRepository,
        )
        // fork: failed background tasks, shown by the app (a failed series download used to be silent)
        val taskFailures = MutableSharedFlow<TaskFailure>(extraBufferCapacity = 16)
        val taskProcessor = TaskProcessor(
            tasksRepository = repositories.tasksRepository,
            taskHandler = taskHandler,
            taskAddedEvents = taskAddedEventFlow,
            logJournalRepository = repositories.logJournalRepository,
            taskFailures = taskFailures,
        )

        // fork: keep local libraries' metadata files (edits, reading progress) current
        val localSidecarWriter = LocalSidecarWriter(
            access = LocalFolderAccess(),
            localLibraries = repositories.localLibraryRepository,
            books = repositories.bookRepository,
            bookMetadata = repositories.bookMetadataRepository,
            series = repositories.seriesRepository,
            seriesMetadata = repositories.seriesMetadataRepository,
            progress = repositories.readProgressRepository,
            thumbnails = repositories.thumbnailBookRepository,
        )
        LocalSidecarSync(writer = localSidecarWriter, scope = moduleScope).start(komgaEvents)
        // fork: Find details saving on local series, with undo
        val localSeriesDetails = LocalSeriesDetails(
            access = LocalFolderAccess(),
            localLibraries = repositories.localLibraryRepository,
            series = repositories.seriesRepository,
            seriesMetadata = repositories.seriesMetadataRepository,
            books = repositories.bookRepository,
            thumbnails = repositories.thumbnailSeriesRepository,
            updateMetadata = actions.get(),
            writer = localSidecarWriter,
            events = komgaEvents,
            scope = moduleScope,
        )
        // fork: downloaded Komga books get the same metadata files, so a download folder can become a local library
        val downloadSidecars = DownloadSidecarWriter(
            access = LocalFolderAccess(),
            libraries = repositories.libraryRepository,
            servers = repositories.mediaServerRepository,
            books = repositories.bookRepository,
            bookMetadata = repositories.bookMetadataRepository,
            series = repositories.seriesRepository,
            seriesMetadata = repositories.seriesMetadataRepository,
            progress = repositories.readProgressRepository,
            userOf = { serverAccounts.on(it) },
        )
        DownloadSidecarSync(writer = downloadSidecars, scope = moduleScope).start(
            events = listOf(komgaEvents, komgaServerEvents.map { it.event }, serverConnections.backgroundEvents),
            downloaded = bookDownloadEvents.filterIsInstance<DownloadEvent.BookDownloadCompleted>().map { it.bookId },
        )
        taskProcessor.initialize()

        // fork: local libraries: folders on this device read in place, scanned when the app starts
        val localAccess = LocalFolderAccess()
        val localLibraries = LocalLibraries(
            access = localAccess,
            localLibraries = repositories.localLibraryRepository,
            libraries = repositories.libraryRepository,
            series = repositories.seriesRepository,
            books = repositories.bookRepository,
            scanner = LocalLibraryScanner(
                access = localAccess,
                archives = LocalArchiveReader(archivePasswords),
                // its own instance: the readers' one keeps the open PDF to themselves
                pdf = createPdfExtractor(),
                covers = localCoverMaker,
                seriesRepository = repositories.seriesRepository,
                seriesMetadataRepository = repositories.seriesMetadataRepository,
                aggregationRepository = repositories.bookMetadataAggregationRepository,
                bookRepository = repositories.bookRepository,
                bookMetadataRepository = repositories.bookMetadataRepository,
                mediaRepository = repositories.mediaRepository,
                thumbnailRepository = repositories.thumbnailBookRepository,
                readProgressRepository = repositories.readProgressRepository,
                aggregateSeries = { actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
                transactionTemplate = repositories.transactionTemplate,
                seriesThumbnails = repositories.thumbnailSeriesRepository,
                passwordsForNow = archivePasswords::forNow,
            ),
            libraryDelete = actions.get(),
            passwords = archivePasswords,
            media = repositories.mediaRepository,
            downloadsDirectory = repositories.offlineSettingsRepository.getDownloadDirectory(),
            events = komgaEvents,
            scope = moduleScope,
        )
        val startupScan = localLibraries.rescanAll(atStart = true)
        val missingDownloads = missingDownloads(localAccess, actions)
        val folderWatch = LocalFolderWatch(
            check = localLibraries::checkQuietly,
            missing = {
                localLibraries.missingFolders().map {
                    LocalFolderWatch.Trouble.Folder(
                        it.id, it.name, it.colour, noLeave = it.noLeave, key = it.key, libraryIds = it.libraryIds,
                    )
                } +
                    listOfNotNull(missingDownloadFolder(localAccess) ?: missingBooks(missingDownloads))
            },
            scope = moduleScope,
            isVisible = isVisible,
            startupScan = startupScan,
        )
        if (watchesFolders) folderWatch.start()
        val keptLibraries = keptLibrariesOf(localAccess, repositories, localLibraries)
        // fork (6 Dec): a server logged out of can be removed, its downloads deleted or kept as local libraries
        val serverRemoval = ServerRemoval(
            servers = repositories.mediaServerRepository,
            libraries = repositories.libraryRepository,
            books = repositories.bookRepository,
            deleteServer = actions.get(),
            localLibraries = localLibraries,
            access = localAccess,
            savedServers = savedServers,
        )

        return OfflineDependencies(
            actions = actions,
            taskEmitter = taskEmitter,
            komgaEvents = komgaEvents,
            bookDownloadEvents = bookDownloadEvents,
            downloadService = downloadService,
            repositories = repositories,
            fileService = fileService,
            komgaApi = komgaApi,
            localLibraries = localLibraries,
            localKomgaApi = localKomgaApi,
            copyKomgaApi = copyKomgaApi,
            komgaServerEvents = komgaServerEvents,
            downloadSidecars = downloadSidecars,
            taskFailures = taskFailures,
            localSeriesDetails = localSeriesDetails,
            startupScan = startupScan,
            folderWatch = folderWatch,
            missingDownloads = missingDownloads,
            localBookCopies = snd.komelia.offline.local.LocalBookCopyStore(localAccess, repositories.seriesRepository),
            savedServers = savedServers,
            serverConnections = serverConnections,
            itemOwners = itemOwners,
            deviceApiOf = { deviceApiOf(it, downloadedOnly = false) },
            downloadsApiOf = { deviceApiOf(it, downloadedOnly = true) },
            offlineTogether = offlineTogether,
            togetherKomgaApi = togetherKomgaApi,
            serverRemoval = serverRemoval,
            keptLibraries = keptLibraries,
            offlineLibraries = {
                val others = offlineTogether.others()
                    .flatMap { deviceApiOf(it.url, downloadedOnly = true)?.libraryApi?.getLibraries().orEmpty() }
                (komgaApi.libraryApi.getLibraries() + others).distinctBy { it.id }
            },
        )
    }

    /**
     * fork: only what books opened from another app need (see [OpenedFiles]); this module then has a database of its
     * own for them, and [initDependencies] isn't called.
     */
    fun initOpenedFiles(): OpenedFiles {
        val komgaEvents = MutableSharedFlow<KomgaEvent>(extraBufferCapacity = 64, onBufferOverflow = DROP_OLDEST)
        val actions = createActions(
            isOffline = isOffline,
            downloadsDirectory = repositories.offlineSettingsRepository.getDownloadDirectory(),
            komgaEvents = komgaEvents,
            taskEmitter = OfflineTaskEmitter(
                tasksRepository = repositories.tasksRepository,
                tasksFlow = MutableSharedFlow(extraBufferCapacity = 64, onBufferOverflow = DROP_OLDEST),
                localLibraryRepository = repositories.localLibraryRepository,
            ),
        )
        val user = MutableStateFlow(LocalDevice.USER_ID)
        return OpenedFiles(
            repositories = repositories,
            scanner = LocalLibraryScanner(
                access = LocalFolderAccess(),
                archives = LocalArchiveReader(archivePasswords),
                pdf = createPdfExtractor(),
                covers = null,
                seriesRepository = repositories.seriesRepository,
                seriesMetadataRepository = repositories.seriesMetadataRepository,
                aggregationRepository = repositories.bookMetadataAggregationRepository,
                bookRepository = repositories.bookRepository,
                bookMetadataRepository = repositories.bookMetadataRepository,
                mediaRepository = repositories.mediaRepository,
                thumbnailRepository = repositories.thumbnailBookRepository,
                readProgressRepository = repositories.readProgressRepository,
                aggregateSeries = { actions.get<SeriesAggregateBookMetadataAction>().execute(it) },
                transactionTemplate = repositories.transactionTemplate,
                passwordsForNow = archivePasswords::forNow,
            ),
            passwords = archivePasswords,
            bookApi = OfflineBookApi(
                mediaRepository = repositories.mediaRepository,
                komeliaBookRepository = repositories.bookDtoRepository,
                bookRepository = repositories.bookRepository,
                thumbnailBookRepository = repositories.thumbnailBookRepository,
                readProgressRepository = repositories.readProgressRepository,
                actions = actions,
                fileContentExtractors = BookContentExtractors(
                    createDivinaExtractors(), createEpubExtractor(), createPdfExtractor(),
                ),
                offlineUserId = user,
            ),
            seriesApi = OfflineSeriesApi(
                actions = actions,
                seriesDtoRepository = repositories.seriesDtoRepository,
                seriesThumbnailRepository = repositories.thumbnailSeriesRepository,
                seriesRepository = repositories.seriesRepository,
                libraryRepository = repositories.libraryRepository,
                bookRepository = repositories.bookRepository,
                thumbnailBookRepository = repositories.thumbnailBookRepository,
                offlineUserId = user,
            ),
        )
    }

    /** The download folder when there are downloads and it can't be read (on a card that was taken out, say). */
    private suspend fun missingDownloadFolder(access: LocalFolderAccess): LocalFolderWatch.Trouble.Folder? {
        val key = access.locationKey(repositories.offlineSettingsRepository.getDownloadDirectory().first())
        if (access.isReachable(key)) return null
        val local = repositories.localLibraryRepository.findAll().map { it.libraryId }.toSet()
        if ((repositories.bookRepository.findLibrariesWithDownloads() - local).isEmpty()) return null
        return LocalFolderWatch.Trouble.Folder(
            DOWNLOAD_FOLDER, access.displayPath(key), colour = null, Kind.DOWNLOADS, noLeave = !access.hasLeave(key),
            key = key,
        )
    }

    private suspend fun missingBooks(downloads: MissingDownloads): LocalFolderWatch.Trouble.Folder? {
        val count = downloads.look().size
        if (count == 0) return null
        return LocalFolderWatch.Trouble.Folder(
            DOWNLOADED_BOOKS, name = "", colour = null, kind = Kind.DOWNLOADED_BOOKS, books = count,
        )
    }

    private fun missingDownloads(access: LocalFolderAccess, actions: OfflineActions) = MissingDownloads(
        downloaded = { repositories.bookRepository.findAllDownloaded() },
        localLibraries = { repositories.localLibraryRepository.findAll().map { it.libraryId }.toSet() },
        files = DownloadFiles(access),
        forget = { id ->
            val book = repositories.bookRepository.find(id)
            val removal = actions.get<DownloadRemoveAction>()
            when {
                book == null -> Unit
                removal.keepsListing(book.libraryId) -> removal.removeBook(id, deleteFile = false)
                else -> actions.get<BookDeleteAction>().execute(id, deleteFile = false)
            }
        },
    )

    private fun serverConnection(
        url: String,
        actions: OfflineActions,
        removal: KomgaCopyRemoval,
        taskEmitter: OfflineTaskEmitter,
        komgaEvents: MutableSharedFlow<KomgaEvent>,
        komgaServerEvents: MutableSharedFlow<ServerEvent>,
    ): ServerConnection {
        val clients = clientsOf(url)
        return ServerConnection(
            url = url,
            clients = clients,
            sync = KomgaServerSync(
                url, clients, repositories, actions, removal, taskEmitter, komgaEvents, moduleScope,
                retryAfter = connectionTimings.syncRetry,
            ),
            shownSignIn = signIn,
            shownUrl = onlineServerUrl,
            isOffline = isOffline,
            shownEvents = komgaServerEvents,
            isConnectedElsewhere = { user -> isConnectedElsewhere(user, url) },
            timings = connectionTimings,
            isVisible = isVisible,
            parent = moduleScope,
            dropIdleConnections = dropIdleConnections,
            canSignInOnPage = { canSignInOnPage(url) },
        )
    }

    /** Komga's user ids are random: the same one under another address signed in to is the same server. */
    private suspend fun isConnectedElsewhere(user: KomgaUser, url: String): Boolean {
        val known = repositories.mediaServerRepository.findByUserId(user.id)
        return known != null && known.url != url && known.signedIn
    }

    // one line per offline action; a flat list is easier to scan than groups split across functions
    @Suppress("LongMethod")
    private fun createActions(
        isOffline: StateFlow<Boolean>,
        downloadsDirectory: Flow<PlatformFile>,
        komgaEvents: MutableSharedFlow<KomgaEvent>,
        taskEmitter: OfflineTaskEmitter
    ): OfflineActions {

        val bookDeleteManyAction = BookDeleteManyAction(
            bookRepository = repositories.bookRepository,
            bookMetadataRepository = repositories.bookMetadataRepository,
            thumbnailBookRepository = repositories.thumbnailBookRepository,
            mediaRepository = repositories.mediaRepository,
            readProgressRepository = repositories.readProgressRepository,
            transactionTemplate = repositories.transactionTemplate,
            komgaEvents = komgaEvents,
            taskEmitter = taskEmitter
        )
        val seriesDeleteAction = SeriesDeleteAction(
            seriesRepository = repositories.seriesRepository,
            seriesMetadataRepository = repositories.seriesMetadataRepository,
            seriesThumbnailSeriesRepository = repositories.thumbnailSeriesRepository,
            bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
            bookRepository = repositories.bookRepository,
            bookDeleteManyAction = bookDeleteManyAction,
            transactionTemplate = repositories.transactionTemplate,
            komgaEvents = komgaEvents,
            isOffline = isOffline,
        )
        val seriesDeleteManyAction = SeriesDeleteManyAction(
            seriesRepository = repositories.seriesRepository,
            seriesMetadataRepository = repositories.seriesMetadataRepository,
            seriesThumbnailSeriesRepository = repositories.thumbnailSeriesRepository,
            bookRepository = repositories.bookRepository,
            bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
            readProgressRepository = repositories.readProgressRepository,
            bookDeleteManyAction = bookDeleteManyAction,
            komgaEvents = komgaEvents,
            transactionTemplate = repositories.transactionTemplate
        )
        val userDeleteAction = UserDeleteAction(
            userRepository = repositories.userRepository,
            readProgressRepository = repositories.readProgressRepository,
            settingsRepository = repositories.offlineSettingsRepository,
            transactionTemplate = repositories.transactionTemplate,
            komgaEvents = komgaEvents
        )
        val libraryDeleteAction = LibraryDeleteAction(
            libraryRepository = repositories.libraryRepository,
            seriesRepository = repositories.seriesRepository,
            seriesDeleteManyAction = seriesDeleteManyAction,
            transactionTemplate = repositories.transactionTemplate,
            komgaEvents = komgaEvents,
        )
        val bookDeleteAction = BookDeleteAction(
            bookRepository = repositories.bookRepository,
            bookMetadataRepository = repositories.bookMetadataRepository,
            thumbnailBookRepository = repositories.thumbnailBookRepository,
            readProgressRepository = repositories.readProgressRepository,
            transactionTemplate = repositories.transactionTemplate,
            mediaRepository = repositories.mediaRepository,
            komgaEvents = komgaEvents,
            taskEmitter = taskEmitter,
            isOffline = isOffline,
            seriesDeleteAction = seriesDeleteAction,
        )
        val mediaServerDeleteAction = MediaServerDeleteAction(
            mediaServerRepository = repositories.mediaServerRepository,
            libraryRepository = repositories.libraryRepository,
            userRepository = repositories.userRepository,
            transactionTemplate = repositories.transactionTemplate,
            libraryDeleteAction = libraryDeleteAction,
            userDeleteAction = userDeleteAction,
        )

        return OfflineActions(
            listOf(
                bookDeleteManyAction,
                seriesDeleteManyAction,
                userDeleteAction,
                libraryDeleteAction,
                mediaServerDeleteAction,
                DownloadRemoveAction(
                    libraryRepository = repositories.libraryRepository,
                    seriesRepository = repositories.seriesRepository,
                    bookRepository = repositories.bookRepository,
                    mediaRepository = repositories.mediaRepository,
                    settingsRepository = repositories.offlineSettingsRepository,
                    komgaEvents = komgaEvents,
                    taskEmitter = taskEmitter,
                ),
                KomgaCopyDropAction(
                    libraryRepository = repositories.libraryRepository,
                    seriesRepository = repositories.seriesRepository,
                    bookRepository = repositories.bookRepository,
                    seriesDeleteAction = seriesDeleteAction,
                    libraryDeleteAction = libraryDeleteAction,
                    copyStateRepository = repositories.komgaCopyStateRepository,
                    bookDeleteAction = bookDeleteAction,
                ),

                BookAnalyzeAction(),
                bookDeleteAction,
                BookDeleteFilesAction(downloadsDirectory),
                BookMarkRemoteDeletedAction(
                    bookRepository = repositories.bookRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
                BookMetadataRefreshAction(),
                BookMetadataUpdateAction(
                    bookRepository = repositories.bookRepository,
                    bookMetadataRepository = repositories.bookMetadataRepository,
                    aggregateSeries = SeriesAggregateBookMetadataAction(
                        bookRepository = repositories.bookRepository,
                        bookMetadataRepository = repositories.bookMetadataRepository,
                        bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
                        transactionTemplate = repositories.transactionTemplate
                    ),
                    komgaEvents = komgaEvents,
                ),
                BookThumbnailDeleteAction(
                    repositories.bookRepository, repositories.thumbnailBookRepository,
                    repositories.localLibraryRepository, komgaEvents,
                ),
                BookThumbnailSelectAction(
                    repositories.bookRepository, repositories.thumbnailBookRepository,
                    repositories.localLibraryRepository, komgaEvents,
                ),
                BookThumbnailUploadAction(
                    repositories.bookRepository, repositories.thumbnailBookRepository,
                    repositories.localLibraryRepository, komgaEvents,
                ),
                BookKomgaImportAction(
                    bookRepository = repositories.bookRepository,
                    bookMetadataRepository = repositories.bookMetadataRepository,
                    thumbnailBookRepository = repositories.thumbnailBookRepository,
                    readProgressRepository = repositories.readProgressRepository,
                    mediaRepository = repositories.mediaRepository,
                    logJournalRepository = repositories.logJournalRepository,
                    bookClient = komgaClientFactory.bookClient(),
                    taskEmitter = taskEmitter,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),

                LibraryAddAction(
                    libraryRepository = repositories.libraryRepository,
                    events = komgaEvents
                ),
                LibraryAnalyzeAction(),
                LibraryEmptyTrashAction(),
                LibraryKomgaImportAction(
                    libraryRepository = repositories.libraryRepository,
                    mediaServerRepository = repositories.mediaServerRepository,
                    userRepository = repositories.userRepository,
                    logJournalRepository = repositories.logJournalRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
                LibraryPatchAction(),
                LibraryRefreshMetadataAction(),
                LibraryScanAction(),

                ProgressCompleteForBookAction(
                    mediaRepository = repositories.mediaRepository,
                    readProgressRepository = repositories.readProgressRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),
                ProgressCompleteForSeriesAction(
                    readProgressRepository = repositories.readProgressRepository,
                    bookRepository = repositories.bookRepository,
                    mediaRepository = repositories.mediaRepository,
                    userRepository = repositories.userRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),
                ProgressDeleteForBookAction(
                    readProgressRepository = repositories.readProgressRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),
                // fork (23 Dec): was forgotten: a series couldn't be marked as unread offline or in a local library
                ProgressDeleteForSeriesAction(
                    readProgressRepository = repositories.readProgressRepository,
                    bookRepository = repositories.bookRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),
                ProgressMarkAction(
                    mediaRepository = repositories.mediaRepository,
                    readProgressRepository = repositories.readProgressRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),
                ProgressMarkProgressionAction(
                    mediaRepository = repositories.mediaRepository,
                    readProgressRepository = repositories.readProgressRepository,
                    transactionTemplate = repositories.transactionTemplate,
                    komgaEvents = komgaEvents
                ),

                SeriesAddThumbnailAction(),
                SeriesAggregateBookMetadataAction(
                    bookRepository = repositories.bookRepository,
                    bookMetadataRepository = repositories.bookMetadataRepository,
                    bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
                SeriesAnalyzeAction(),
                seriesDeleteAction,
                SeriesDeleteThumbnailAction(),
                SeriesKomgaImportAction(
                    seriesRepository = repositories.seriesRepository,
                    seriesMetadataRepository = repositories.seriesMetadataRepository,
                    thumbnailSeriesRepository = repositories.thumbnailSeriesRepository,
                    bookMetadataAggregationRepository = repositories.bookMetadataAggregationRepository,
                    logJournalRepository = repositories.logJournalRepository,
                    seriesClient = komgaClientFactory.seriesClient(),
                    transactionTemplate = repositories.transactionTemplate
                ),
                SeriesRefreshMetadataAction(),
                SeriesSelectThumbnailAction(),
                SeriesUpdateMetadataAction(
                    seriesRepository = repositories.seriesRepository,
                    seriesMetadataRepository = repositories.seriesMetadataRepository,
                    komgaEvents = komgaEvents,
                ),

                SyncEntrySaveAction(repositories.logJournalRepository),
                SyncReadProgressAction(
                    bookClient = komgaClientFactory.bookClient(),
                    bookMetadataRepository = repositories.bookMetadataRepository,
                    readProgressRepository = repositories.readProgressRepository,
                    mediaServerRepository = repositories.mediaServerRepository,
                    userRepository = repositories.userRepository,
                    logJournalRepository = repositories.logJournalRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
                MediaServerSaveAction(
                    mediaServerRepository = repositories.mediaServerRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
                UserKomgaImportAction(
                    userRepository = repositories.userRepository,
                    transactionTemplate = repositories.transactionTemplate
                ),
            )
        )
    }

    protected abstract fun createDivinaExtractors(): List<DivinaExtractor>
    protected abstract fun createEpubExtractor(): EpubExtractor?
    protected open fun createPdfExtractor(): PdfExtractor? = null
    protected abstract fun createPlatformDownloadManager(
        downloadService: BookDownloadService,
        logJournalRepository: LogJournalRepository,
        events: MutableSharedFlow<DownloadEvent>,
    ): PlatformDownloadManager
}

/** fork (6 Dec): kept libraries move with the download location (outside [OfflineModule], which is big enough). */
private fun keptLibrariesOf(access: LocalFolderAccess, repositories: OfflineRepositories, local: LocalLibraries) =
    KeptLibraries(
        access = access,
        localLibraries = repositories.localLibraryRepository,
        libraries = repositories.libraryRepository,
        series = repositories.seriesRepository,
        books = repositories.bookRepository,
        rescan = { local.rescan(it).join() },
    )

/** The download folder's id among the folders the bud tells of. */
private const val DOWNLOAD_FOLDER = LocalLibraries.DOWNLOADS_FOLDER_ID
private const val DOWNLOADED_BOOKS = "downloaded books"
