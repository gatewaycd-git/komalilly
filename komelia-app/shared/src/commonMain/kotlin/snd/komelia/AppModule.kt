// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.heartbeat.readRefusedCertificates
import snd.komelia.faults.FaultLog
import snd.komelia.http.ServerAnswering
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import snd.komelia.remembered.RememberedStart
import snd.komelia.offline.server.ItemOwners
import snd.komelia.api.OtherServerApis
import snd.komelia.api.OfflineOtherServers
import snd.komelia.api.OfflineTogetherLookup
import snd.komelia.api.OtherServers
import snd.komelia.offline.server.ServerEvent
import snd.komelia.offline.server.ServerSignIn
import snd.komelia.offline.sync.ServerClockWatch
import snd.komelia.offline.tasks.toTheUser
import snd.komelia.http.ServerSessions
import snd.komelia.http.withSignIns
import snd.komelia.api.DeviceProgressMirror
import snd.komelia.api.ProgressMirror
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import snd.komelia.http.PlainHttpChoices
import snd.komelia.http.PlainHttpGuard
import snd.komelia.offline.server.model.OfflineMediaServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import snd.komelia.AppNotification
import snd.komelia.api.LocalFirstBookApi
import snd.komelia.api.LocalFirstSeriesApi
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.api.RemoteActuatorApi
import snd.komelia.api.RemoteAnnouncementsApi
import snd.komelia.api.RemoteApi
import snd.komelia.api.RemoteBookApi
import snd.komelia.api.RemoteCollectionsApi
import snd.komelia.api.RemoteFileSystemApi
import snd.komelia.api.RemoteLibraryApi
import snd.komelia.api.RemoteReadListApi
import snd.komelia.api.OldServerNotice
import snd.komelia.api.RemoteReferentialApi
import snd.komelia.api.RemoteSeriesApi
import snd.komelia.api.RemoteSettingsApi
import snd.komelia.api.RemoteTaskApi
import snd.komelia.api.RemoteUserApi
import snd.komelia.http.ApiKeyStore
import snd.komelia.image.BookImageLoader
import snd.komelia.image.KomeliaImageDecoder
import snd.komelia.image.KomeliaPanelDetector
import snd.komelia.image.KomeliaUpscaler
import snd.komelia.image.PdfPages
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.coil.CoilAwareDecoder
import snd.komelia.image.coil.CoilDecoder
import snd.komelia.image.coil.FileMapper
import snd.komelia.image.coil.KomeliaFetcherFactory
import snd.komelia.image.coil.SavedCovers
import snd.komelia.finder.createFindDetails
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import snd.komelia.image.processing.ColorCorrectionStep
import snd.komelia.image.processing.CropBordersStep
import snd.komelia.image.processing.ImageProcessingPipeline
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.OfflineDependencies
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.book.KomgaBookId
import snd.komelia.api.ListOwners
import snd.komelia.api.LocalRoutingApi
import snd.komelia.api.LocalLibraryLookup
import snd.komelia.offline.local.DecoderCoverMaker
import snd.komelia.offline.OfflineModule
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.opened.OpenedFilesSource
import snd.komelia.offline.user.model.accountOf
import snd.komelia.onnxruntime.OnnxRuntime
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.ui.error.notificationsWithWords
import snd.komelia.ui.DependencyContainer
import snd.komelia.ui.error.tellFailuresIn
import snd.komelia.updates.OnnxModelDownloader
import snd.komelia.updates.OnnxRuntimeInstaller
import snd.komelia.updates.UpdateClient
import snd.komf.client.KomfClientFactory
import snd.komf.client.KomfMangaBakaClient
import snd.komga.client.KomgaClientFactory
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser
import kotlin.time.measureTimedValue

private val logger = KotlinLogging.logger("snd.komelia.AppModule")

abstract class AppModule {
    protected val initScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    protected val appNotifications = notificationsWithWords()
    private var onOldServer: (url: String) -> Unit = {}

    /** fork: the app is on screen; Android says when it isn't, and servers aren't asked how they are then. */
    protected open val isVisible: Flow<Boolean> = flowOf(true)

    // wiring: one step per dependency, in the order they are needed; splitting it would only scatter the list
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    suspend fun initDependencies(): DependencyContainer {
        beforeInit()
        val appRepositories = createAppRepositories()
        val offlineRepositories = createOfflineRepositories()
        // plain http:// is refused unless the "Allow plain HTTP" setting is on (installed with config so every
        // client derived from these keeps the guard)
        val allowPlainHttp = appRepositories.settingsRepository.getAllowPlainHttp().stateIn(initScope)
        // fork (several servers, step 6): each server its own choice, once the device's data is up
        val knownServers = MutableStateFlow<List<OfflineMediaServer>>(
            offlineRepositories?.mediaServerRepository?.findAll().orEmpty()
        )
        val plainHttp = PlainHttpChoices(
            servers = { knownServers.value.associate { it.url to it.plainHttpAllowed } },
            others = { allowPlainHttp.value },
        )
        val guardPlainHttp: HttpClient.() -> HttpClient = {
            if (!enforcePlainHttpSetting) this
            else config { install(PlainHttpGuard) { isAllowed = plainHttp::isAllowed } }
        }
        // fork: covers live in the HTTP client's disk cache; "Keep more covers" makes it bigger (read at start-up)
        val coverCacheBytes =
            if (appRepositories.settingsRepository.getLargeCoverCache().first()) LARGE_COVER_CACHE_BYTES
            else COVER_CACHE_BYTES
        // fork (19 Dec): each server's clock noted from its answers, so progress read offline goes up in the right
        // order even when this device's clock is wrong (ServerClocks)
        val watchClocks: HttpClient.() -> HttpClient = { config { install(ServerClockWatch) } }
        // fork (several servers): each server's sign-in apart; a request gets those of the server it goes to
        val sessions = ServerSessions(appRepositories.secretsRepository)
        val ktor = createKtorClient(coverCacheBytes).guardPlainHttp().watchClocks().withSignIns(sessions)
        val ktorWithoutCache = createKtorClientWithoutCache().guardPlainHttp().watchClocks().withSignIns(sessions)

        val updateClient = UpdateClient(
            ktor = ktor.config {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            },
            ktorWithoutCache = ktorWithoutCache.config {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            }
        )

        val baseUrl = appRepositories.settingsRepository.getServerUrl().stateIn(initScope)
        val komfUrl = appRepositories.komfSettingsRepository.getKomfUrl().stateIn(initScope)
        val komfEnabled = appRepositories.komfSettingsRepository.getKomfEnabled()
        val mangaBakaEnabled = appRepositories.komfSettingsRepository.getMangaBakaEnabled()

        sessions.load(baseUrl.value)
        val cookiesStorage = sessions.cookiesByAddress { baseUrl.value }
        // fork (several servers): a client that only ever talks to the server at [url], with its sign-in
        fun clientsOf(url: String, http: HttpClient): KomgaClientFactory = KomgaClientFactory.Builder()
            .ktor(http)
            .baseUrl { url }
            .cookieStorage(sessions.cookiesOf(url))
            .apiKey { sessions.session(url).apiKey }
            .build()

        val apiKeyStore = ApiKeyStore(baseUrl, sessions) { clientsOf(it, ktorWithoutCache).userClient().getMe() }

        val komgaClientFactory = KomgaClientFactory.Builder()
            .ktor(ktor)
            .baseUrl { baseUrl.value }
            .cookieStorage(cookiesStorage)
            .apiKey { apiKeyStore.apiKey }
            .build()

        val komgaClientFactoryNoCache = KomgaClientFactory.Builder()
            .ktor(ktorWithoutCache)
            .baseUrl { baseUrl.value }
            .cookieStorage(cookiesStorage)
            .apiKey { apiKeyStore.apiKey }
            .build()

        // fork: the same client asking the HTTP cache only, never the network: covers saved while online, for
        // Komga series and books that have none offline (see SavedCovers)
        val ownerUrls = OwnerUrls()
        val savedCovers = if (!hasCoverCache) null else {
            val cacheOnly = ktor.config {
                install(DefaultRequest) { header(HttpHeaders.CacheControl, "only-if-cached, max-stale=2147483647") }
            }
            // fork (several servers): under the address of the item's own server
            val coverClients = MutableStateFlow<Map<String, KomgaClientFactory>>(emptyMap())
            fun coversOf(url: String): KomgaClientFactory {
                coverClients.value[url]?.let { return it }
                val created = clientsOf(url, cacheOnly)
                coverClients.update { if (url in it) it else it + (url to created) }
                return coverClients.value.getValue(url)
            }
            SavedCovers(
                seriesCover = {
                    coversOf(ownerUrls.ofSeries(it) ?: baseUrl.value).seriesClient().getDefaultThumbnail(it)
                },
                bookCover = { coversOf(ownerUrls.ofBook(it) ?: baseUrl.value).bookClient().getDefaultThumbnail(it) },
            )
        }

        // fork: "Find details" (desktop and Android). Its own client without the HTTP cache: answers are kept in
        // memory for a day instead, and nothing of it should outlive the app
        val findDetails = if (!hasCoverCache) null else createFindDetails(
            settings = appRepositories.settingsRepository,
            secrets = appRepositories.secretsRepository,
            httpClient = ktorWithoutCache,
            copies = appRepositories.findDetailsCopiesRepository,
        )

        val komfClientFactory = KomfClientFactory.Builder()
            .baseUrl { komfUrl.value }
            .ktor(ktor)
            .build()
        val komfMangaBaka = komfEnabled.combine(mangaBakaEnabled) { komf, mangabaka -> komf && mangabaka }
            .map { enabled -> if (enabled) komfClientFactory.mangaBaka() else null }

        val imageDecoder = createImageDecoder()

        val isOffline = offlineRepositories?.offlineSettingsRepository?.getOfflineMode()?.stateIn(initScope)
            ?: MutableStateFlow(false)
        val preferLocalContent = offlineRepositories?.offlineSettingsRepository?.getPreferLocalContent()
            ?.stateIn(initScope)
            ?: MutableStateFlow(false)
        val useNewLookups = appRepositories.settingsRepository.getUseNewLookups().stateIn(initScope)
        onOldServer = OldServerNotice(
            settings = appRepositories.settingsRepository,
            notifications = appNotifications,
            nameOf = { url -> offlineRepositories?.mediaServerRepository?.findByUrl(url)?.name },
            scope = initScope,
        )::onOldServer
        val currentUserFlow = MutableStateFlow<KomgaUser?>(null)
        val signInFlow = MutableStateFlow<ServerSignIn?>(null)
        val currentServerUrl = appRepositories.settingsRepository.getServerUrl().stateIn(initScope)

        // Online, but the server has been down past the timeout and this server's books were downloaded:
        // read from the downloaded data, exactly like offline mode, until the server answers again.
        // Driven by the heartbeat below.
        val serverDownFallback = MutableStateFlow(false)
        val useOfflineData = isOffline.combine(serverDownFallback) { offline, fallback -> offline || fallback }
            .stateIn(initScope, SharingStarted.Eagerly, isOffline.value)

        val androidContext = createCoilContext()
        val secrets = appRepositories.secretsRepository
        // one that can't be deleted now is looked for again at the next start
        if (secrets.getSecret(UNASKED_PASSWORDS) != null) runCatching { secrets.deleteSecret(UNASKED_PASSWORDS) }
        val archivePasswords = ArchivePasswords(
            read = { appRepositories.secretsRepository.getSecret(ARCHIVE_PASSWORDS) },
            write = { passwords -> appRepositories.secretsRepository.setSecret(ARCHIVE_PASSWORDS, passwords) },
            forget = { appRepositories.secretsRepository.deleteSecret(ARCHIVE_PASSWORDS) },
        )
        val shownServer = appRepositories.settingsRepository.getServerUrl().stateIn(initScope)
        val offlineModule: OfflineDependencies? = offlineRepositories?.let {
            createOfflineModule(
                repositories = offlineRepositories,
                komgaClientFactory = komgaClientFactory,
                signIn = signInFlow
                    .combine(useOfflineData) { signIn, offlineData -> if (offlineData) null else signIn }
                    .stateIn(initScope),
                onlineServerUrl = shownServer,
                isOffline = isOffline,
                clientsOf = { url -> clientsOf(url, ktorWithoutCache) },
            )?.also {
                it.localCoverMaker = DecoderCoverMaker(imageDecoder)
                it.isVisible = isVisible
                it.archivePasswords = archivePasswords
                it.dropIdleConnections = ::dropIdleConnections
            }?.initDependencies()?.copy(
                openedFiles = openedFilesSource { repositories ->
                    createOfflineModule(
                        repositories = repositories,
                        komgaClientFactory = komgaClientFactory,
                        signIn = MutableStateFlow(null),
                        onlineServerUrl = shownServer,
                        isOffline = isOffline,
                        clientsOf = { url -> clientsOf(url, ktorWithoutCache) },
                    )?.also { it.archivePasswords = archivePasswords }
                }
            )
        }
        offlineModule?.savedServers?.all?.drop(1)?.onEach { knownServers.value = it }?.launchIn(initScope)
        // fork (upstream #124): progress read online is also kept on the device for kept books, as the signed-in user
        val progressMirror = offlineModule?.let { DeviceProgressMirror(it) { currentUserFlow.value?.id } }
        ownerUrls.owners = offlineModule?.itemOwners
        // fork: a background task the user asked for that failed (a series download while the server was down, a
        // delete) shows like any other error; it used to go to the offline log only, so nothing visible happened
        offlineModule?.taskFailures?.toTheUser()
            ?.onEach { appNotifications.addErrorNotification(it) }
            ?.launchIn(initScope)
        offlineModule?.bookDownloadEvents?.tellFailuresIn(appNotifications, initScope)

        // fork: local libraries (folders on this device) are read from the device whatever the data source
        val sharedState = MutableStateFlow<KomgaAuthenticationState?>(null) // made further down, from the api
        val localLookup = offlineRepositories?.let { repos ->
            object : LocalLibraryLookup {
                override suspend fun localLibraryIds() =
                    repos.localLibraryRepository.findAll().map { it.libraryId }.toSet()

                override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) =
                    repos.seriesRepository.find(seriesId)?.libraryId
                override suspend fun libraryOfBook(bookId: KomgaBookId) = repos.bookRepository.find(bookId)?.libraryId
                override suspend fun allLibrariesFromDevice() = offlineModule?.komgaCopySync?.hasCopy() == true
                override suspend fun knownLibraries(): List<KomgaLibrary> {
                    val state = sharedState.value ?: return emptyList()
                    // the other servers' and this device's are listed on their own
                    return state.knownLibraries().filter { library ->
                        val owner = offlineModule?.itemOwners?.ofLibrary(library.id)
                        owner == null || owner.url == state.serverUrl.value
                    }
                }
            }
        }

        // fork (several servers): the events of the servers that aren't shown reach the screens with the device's own
        val deviceEvents = offlineModule?.let { module ->
            val others = module.serverConnections?.backgroundEvents ?: emptyFlow()
            merge(module.komgaEvents, others.filter(::isAboutItems))
                .shareIn(initScope, SharingStarted.Eagerly)
        }

        // fork (several servers): the other servers' APIs, with (covers, lists) or without (pages) the HTTP cache
        val listOwners = ListOwners()
        fun otherServers(http: HttpClient): OtherServerApis? {
            val module = offlineModule ?: return null
            val connections = module.serverConnections ?: return null
            val owners = module.itemOwners ?: return null
            return OtherServerApis(
                connections = connections,
                owners = owners,
                isOffline = isOffline,
                online = { connection ->
                    createRemoteApi(
                        komgaClientFactory = clientsOf(connection.url, http),
                        offlineRepositories = offlineRepositories,
                        offlineEvents = null,
                        serverEvents = null,
                        serverUrl = { connection.url },
                        komfMangaBaka = komfMangaBaka,
                        localBookApi = module.komgaApi.bookApi,
                        localSeriesApi = module.komgaApi.seriesApi,
                        preferLocalContent = preferLocalContent,
                        useNewLookups = useNewLookups,
                        progressMirror = DeviceProgressMirror(module) { connection.user.value?.id },
                        serverDownloads = { module.downloadsApiOf(connection.url)?.bookApi },
                    )
                },
                fromDevice = module.deviceApiOf,
                copiesKept = { offlineRepositories.offlineSettingsRepository.getKomgaCopyEnabled().first() },
                listOwners = listOwners,
                downloadsOf = module.downloadsApiOf,
            )
        }

        val others = otherServers(ktor)
        val othersWithoutCache = otherServers(ktorWithoutCache)

        // fork (several servers, step 5): only the server shown is down: its items are read from the device, and lists
        // still mix it with the servers that answer
        val othersAnswer = (offlineModule?.serverConnections?.othersAnswer ?: flowOf(false))
            .stateIn(initScope, SharingStarted.Eagerly, false)
        val dataSource = combine(useOfflineData, isOffline, othersAnswer) { offlineData, offline, othersAnswer ->
            DataSource(fromDevice = offlineData, mixed = offlineData && !offline && othersAnswer)
        }.distinctUntilChanged()

        val komgaApi = dataSource.map { source ->
            if (source.fromDevice && offlineModule != null)
                offlineModule.komgaApi.let {
                    if (source.mixed) it.routedLocally(offlineModule, localLookup, others, online = true)
                    else it.routedOffline(offlineModule, localLookup)
                }
            else createRemoteApi(
                komgaClientFactory = komgaClientFactory,
                offlineRepositories = offlineRepositories,
                offlineEvents = deviceEvents,
                serverEvents = offlineModule?.komgaServerEvents,
                serverUrl = { baseUrl.value },
                komfMangaBaka = komfMangaBaka,
                localBookApi = offlineModule?.komgaApi?.bookApi,
                localSeriesApi = offlineModule?.komgaApi?.seriesApi,
                preferLocalContent = preferLocalContent,
                useNewLookups = useNewLookups,
                progressMirror = progressMirror,
            ).routedLocally(offlineModule, localLookup, others, online = true)
        }.stateIn(initScope)

        val komgaNoRemoteCacheApi = dataSource.map { source ->
            if (source.fromDevice && offlineModule != null)
                offlineModule.komgaApi.let {
                    if (source.mixed) it.routedLocally(offlineModule, localLookup, othersWithoutCache, online = true)
                    else it.routedOffline(offlineModule, localLookup)
                }
            else createRemoteApi(
                komgaClientFactory = komgaClientFactoryNoCache,
                offlineRepositories = offlineRepositories,
                offlineEvents = deviceEvents,
                serverEvents = offlineModule?.komgaServerEvents,
                serverUrl = { baseUrl.value },
                komfMangaBaka = komfMangaBaka,
                localBookApi = offlineModule?.komgaApi?.bookApi,
                localSeriesApi = offlineModule?.komgaApi?.seriesApi,
                preferLocalContent = preferLocalContent,
                useNewLookups = useNewLookups,
                progressMirror = progressMirror,
            ).routedLocally(offlineModule, localLookup, othersWithoutCache, online = true)
        }.stateIn(initScope)

        val komgaSharedState = KomgaAuthenticationState(
            userApi = komgaApi.map { it.userApi }.stateIn(initScope),
            libraryApi = komgaApi.map { it.libraryApi }.stateIn(initScope),
            currentUserFlow = currentUserFlow,
            serverUrl = currentServerUrl,
            signInFlow = signInFlow,
        )
        sharedState.value = komgaSharedState

        // fork (several servers): a server signed in to or logged out of: its libraries come or go
        offlineModule?.savedServers?.all
            ?.map { servers -> servers.filter { it.signedIn }.map { it.url }.toSet() }
            ?.distinctUntilChanged()
            ?.drop(1)
            ?.onEach { komgaSharedState.refreshLibraries() }
            ?.launchIn(initScope)

        // pings the actual server (not the offline api) so it also detects when the server comes back
        val serverHeartbeat = offlineRepositories?.offlineSettingsRepository?.let { offlineSettings ->
            val remoteUserClient = komgaClientFactoryNoCache.userClient()
            ServerHeartbeat(
                ping = { remoteUserClient.getMe() },
                isLoggedIn = komgaSharedState.authenticatedUser.map { it != null },
                isOffline = isOffline,
                unreachableTimeoutSeconds = offlineSettings.getServerUnreachableTimeout(),
                scope = initScope,
                isVisible = isVisible,
                dropIdleConnections = ::dropIdleConnections,
            ).also { it.start() }
        }
        serverHeartbeat?.let { heartbeat ->
            // fork: covers of a server not known to answer come from the cache first (see ServerAnswering)
            var watchedUrl: String? = null
            baseUrl.combine(heartbeat.state) { url, state -> url to state.serverReachable }
                .onEach { (url, answers) ->
                    watchedUrl?.takeIf { it != url }?.let { ServerAnswering.forget(it) }
                    watchedUrl = url
                    ServerAnswering.set(url, answers)
                }
                .launchIn(initScope)
            // fork (19 Dec): a refused certificate is read once, for the words on screen
            heartbeat.readRefusedCertificates(baseUrl, initScope)
            appNotifications.serverTroubleShown = {
                val state = heartbeat.state.value
                !isOffline.value && (state.serverDown || state.reconnecting || state.signInNeeded)
            }
            // fork: a failed page load wakes the server check at once, instead of a raw "Failed to connect" message
            appNotifications.onServerUnreachableError = { if (!isOffline.value) heartbeat.wake() }
        }
        if (serverHeartbeat != null && offlineRepositories != null) {
            // only with "Go offline automatically" on; with it off the user is offered "Go offline" instead
            serverHeartbeat.state.map { it.serverDown }
                .combine(offlineRepositories.offlineSettingsRepository.getAutoOfflineOnStartup()) { down, auto ->
                    down to auto
                }
                // fork (several servers, step 5): with another server answering the app just goes on
                .combine(othersAnswer) { (down, auto), othersAnswer -> down && (auto || othersAnswer) }
                // ... and with the sign-in refused, what's on the device is shown until it's renewed
                .combine(serverHeartbeat.state.map { it.signInNeeded }) { fallback, signIn -> fallback || signIn }
                .distinctUntilChanged()
                .onEach { down ->
                    if (!down) {
                        serverDownFallback.value = false
                        return@onEach
                    }
                    // the offline api shows the selected offline user's data: select this account's
                    val server = offlineRepositories.mediaServerRepository.findByUrl(currentServerUrl.value)
                    // the account signed in now, else another of this server's (two people sharing a device and
                    // a server used to get whichever account was stored first, with that account's progress)
                    val signedIn = currentUserFlow.value?.id
                    val user = server?.let { s ->
                        offlineRepositories.userRepository.findAll().accountOf(s.id, signedIn)
                    } ?: return@onEach // nothing downloaded from this server: nothing to fall back to
                    offlineRepositories.offlineSettingsRepository.putUserId(user.id)
                    serverDownFallback.value = true
                }
                .launchIn(initScope)
        }


        val colorCorrectionStep = ColorCorrectionStep(appRepositories.bookColorCorrectionRepository)
        val imagePipeline = createImagePipeline(
            cropBorders = appRepositories.imageReaderSettingsRepository.getCropBorders().stateIn(initScope),
            colorCorrectionStep = colorCorrectionStep
        )
        val onnxRuntimeInstaller = createOnnxRuntimeInstaller(updateClient)
        val onnxModelDownloader = createOnnxModelDownloader(updateClient)
        val onnxRuntime = createOnnxRuntime()

        val upscaler = if (onnxRuntime != null && onnxModelDownloader != null) {
            createUpscaler(
                onnxRuntime,
                onnxModelDownloader,
                appRepositories.imageReaderSettingsRepository
            )
        } else null

        val panelDetector = if (onnxRuntime != null && onnxModelDownloader != null) {
            createPanelDetector(
                onnxRuntime,
                onnxModelDownloader,
                appRepositories.imageReaderSettingsRepository
            )
        } else null

        val coil = createCoil(
            komgaApi = komgaApi,
            komfMangaBaka = komfClientFactory.mangaBaka(),
            context = androidContext,
            decoder = imageDecoder,
            savedCovers = savedCovers,
        )

        val komgaEvents = ManagedKomgaEvents(
            komgaApi = komgaApi,
            memoryCache = coil.memoryCache,
            komgaSharedState = komgaSharedState
        )

        val readerImageFactory = createReaderImageFactory(
            imageDecoder = imageDecoder,
            pipeline = imagePipeline,
            settings = appRepositories.imageReaderSettingsRepository,
            onnxRuntimeUpscaler = upscaler,
        )

        val rememberedStart = RememberedStart(rememberedStartFile)
        val dependencies = DependencyContainer(
            appRepositories = appRepositories,
            apiKeyStore = apiKeyStore,

            komgaApi = komgaApi,
            isOffline = isOffline,
            komfClientFactory = komfClientFactory,
            appNotifications = appNotifications,
            komgaSharedState = komgaSharedState,
            komgaEvents = komgaEvents,

            coilContext = androidContext,
            coilImageLoader = coil,
            imageDecoder = imageDecoder,
            bookImageLoader = createReaderImageLoader(
                bookApi = komgaNoRemoteCacheApi.map { it.bookApi }.stateIn(initScope),
                imageFactory = readerImageFactory,
                imageDecoder = createImageDecoder()
            ),
            readerImageFactory = readerImageFactory,
            windowState = createWindowState(),
            colorCorrectionStep = colorCorrectionStep,
            onnxRuntimeInstaller = onnxRuntimeInstaller,
            onnxModelDownloader = onnxModelDownloader,
            onnxRuntime = onnxRuntime,
            upscaler = upscaler,
            panelDetector = panelDetector,
            offlineDependencies = offlineModule,
            serverHeartbeat = serverHeartbeat,
            serverDownFallback = serverDownFallback,
            findDetails = findDetails,
            switchServer = { url, username ->
                sessions.load(url)
                appRepositories.settingsRepository.putServerUrl(url)
                username?.let { appRepositories.settingsRepository.putCurrentUser(it) }
                baseUrl.first { it == url }
            },
            forgetSignIn = { url ->
                // fork: nothing of a server signed out of is kept to open with
                try {
                    sessions.forget(url)
                } finally {
                    rememberedStart.forget(url)
                }
            },
            // the server's own pages (users, problem books...) ask it, never the device (whose lists mix every server)
            apiOfServer = { url -> others?.onlineApiOf(url, shownToo = !isOffline.value) },
            listOwners = listOwners,
            rememberedStart = rememberedStart,
            faultLog = faultLog,
        )
        afterInit(dependencies)
        return dependencies
    }

    /** False where the platform decides the scheme itself (the web app runs on the server's own page). */
    protected open val enforcePlainHttpSetting: Boolean = true
    /** fork: covers are kept by our HTTP client's disk cache (not the web app, where the browser caches). */
    protected open val hasCoverCache: Boolean = true

    /** fork: the file the app keeps what it opens with in ([RememberedStart]); null keeps nothing (the web app). */
    protected open val rememberedStartFile: kotlinx.io.files.Path? = null

    /** fork: the faults no code caught; nothing is kept on the web app. */
    protected open val faultLog: FaultLog = FaultLog(null)

    /**
     * fork: closes the HTTP client's idle kept-alive connections (ones in use, like live events, stay). Called when a
     * server check timed out: a connection the network dropped without a word looks fine, and requests on it hang.
     */
    protected open fun dropIdleConnections() {}

    /** fork: draws PDF books' pages on the device; null where Komga draws them */
    protected open val pdfPages: PdfPages? = null
    protected open suspend fun beforeInit() = Unit
    protected open suspend fun afterInit(dependencies: DependencyContainer) = Unit

    protected fun createRemoteApi(
        komgaClientFactory: KomgaClientFactory,
        offlineRepositories: OfflineRepositories?,
        offlineEvents: SharedFlow<KomgaEvent>?,
        serverEvents: MutableSharedFlow<ServerEvent>?,
        serverUrl: () -> String,
        komfMangaBaka: Flow<KomfMangaBakaClient?>,
        localBookApi: KomgaBookApi?,
        /** fork: the device's series, for a series Komga deleted whose downloaded books are kept */
        localSeriesApi: KomgaSeriesApi?,
        preferLocalContent: StateFlow<Boolean>,
        useNewLookups: StateFlow<Boolean>,
        progressMirror: ProgressMirror? = null,
        serverDownloads: (suspend () -> KomgaBookApi?)? = null,
    ) = RemoteApi(
        actuatorApi = RemoteActuatorApi(komgaClientFactory.actuatorClient()),
        announcementsApi = RemoteAnnouncementsApi(komgaClientFactory.announcementClient()),
        bookApi = RemoteBookApi(
            bookClient = komgaClientFactory.bookClient(),
            offlineBookRepository = offlineRepositories?.bookRepository
        ).let { remote ->
            val offlineBookRepository = offlineRepositories?.bookRepository
            if (localBookApi != null && offlineBookRepository != null) LocalFirstBookApi(
                remote = remote,
                local = localBookApi,
                offlineBookRepository = offlineBookRepository,
                preferLocal = preferLocalContent,
                notifications = appNotifications,
                progressMirror = progressMirror,
                serverDownloads = serverDownloads ?: { localBookApi },
            )
            else remote
        },
        collectionsApi = RemoteCollectionsApi(komgaClientFactory.collectionClient(), komfMangaBaka),
        fileSystemApi = RemoteFileSystemApi(komgaClientFactory.fileSystemClient()),
        libraryApi = RemoteLibraryApi(komgaClientFactory.libraryClient()),
        readListApi = RemoteReadListApi(
            readListClient = komgaClientFactory.readListClient(),
            offlineBookRepository = offlineRepositories?.bookRepository
        ),
        // fork: Komga 2.0 removes the v1 lookups; use the v2 ones (Komga 1.26.0+) unless switched off or missing
        referentialApi = RemoteReferentialApi(
            referentialClient = komgaClientFactory.referentialClient(),
            ktor = komgaClientFactory.ktor(),
            useNewLookups = { useNewLookups.value },
            serverUrl = serverUrl,
            onOldServer = { onOldServer(it) },
        ),
        seriesApi = RemoteSeriesApi(komgaClientFactory.seriesClient(), komfMangaBaka, komgaClientFactory.ktor()).let {
            if (localSeriesApi != null) LocalFirstSeriesApi(it, localSeriesApi) else it
        },
        settingsApi = RemoteSettingsApi(komgaClientFactory.settingsClient()),
        tasksApi = RemoteTaskApi(komgaClientFactory.taskClient()),
        userApi = RemoteUserApi(komgaClientFactory.userClient()),
        komgaClientFactory = komgaClientFactory,
        offlineEvents = offlineEvents ?: MutableSharedFlow(),
        serverEvents = serverEvents,
        serverUrl = serverUrl,
        isVisible = isVisible,
    )

    protected fun createCoil(
        komgaApi: StateFlow<KomgaApi>,
        komfMangaBaka: KomfMangaBakaClient,
        context: PlatformContext,
        decoder: KomeliaImageDecoder,
        savedCovers: SavedCovers?,
    ): ImageLoader {

        val timed = measureTimedValue {
            val coilAwareDecoder = CoilAwareDecoder(decoder)

            ImageLoader.Builder(context)
                .components {
                    add(FileMapper())
                    add(CoilDecoder.Factory(coilAwareDecoder))
                    add(KomeliaFetcherFactory(komgaApi, komfMangaBaka, coilAwareDecoder, savedCovers))
                }
                .memoryCache(createCoilMemoryCache())
                // fork: no Coil disk cache. Our fetchers hand Coil decoded images, which it never writes to disk;
                // the cover bytes are kept by the HTTP client's cache instead (see createKtorClient)
                .diskCache { null }
                .build()
                .also { loader -> SingletonImageLoader.setSafe { loader } }
        }
        logger.info { "initialized Coil in ${timed.duration}" }
        return timed.value
    }

    protected fun createReaderImageLoader(
        bookApi: StateFlow<KomgaBookApi>,
        imageFactory: ReaderImageFactory,
        imageDecoder: KomeliaImageDecoder
    ): BookImageLoader {
        val diskCache = getReaderCacheDirectory()?.let { kotlinxPath ->
            DiskCache.Builder()
                .directory(kotlinxPath.toString().toPath())
                .build()
        }
        return BookImageLoader(
            bookClient = bookApi,
            readerImageFactory = imageFactory,
            imageDecoder = imageDecoder,
            diskCache = diskCache,
            pdfPages = pdfPages,
        )
    }

    protected fun createImagePipeline(
        cropBorders: StateFlow<Boolean>,
        colorCorrectionStep: ColorCorrectionStep,
    ): ImageProcessingPipeline {
        val pipeline = ImageProcessingPipeline()
        pipeline.addStep(colorCorrectionStep)

        pipeline.addStep(CropBordersStep(cropBorders))
        return pipeline
    }


    protected abstract suspend fun createAppRepositories(): AppRepositories
    protected abstract suspend fun createOfflineRepositories(): OfflineRepositories?
    /** [coverCacheBytes]: size of the HTTP disk cache, where covers are kept (ignored where the browser caches). */
    protected abstract fun createKtorClient(coverCacheBytes: Long): HttpClient
    protected abstract fun createKtorClientWithoutCache(): HttpClient


    /** Where lists are read: [fromDevice] (offline or server down), [mixed] with other servers that answer. */
    private data class DataSource(val fromDevice: Boolean, val mixed: Boolean)

    /**
     * fork: wraps [this] so local libraries go to the device's own data (see [LocalRoutingApi]).
     * fork: local libraries read from the device; online, "All libraries" too (with the Komga copy) when there are
     * local libraries. Offline, lists keep to the downloads.
     */
    private fun KomgaApi.routedLocally(
        offline: OfflineDependencies?,
        lookup: LocalLibraryLookup?,
        others: OtherServers?,
        online: Boolean = false,
    ): KomgaApi {
        val local = offline?.localKomgaApi ?: return this
        val device = if (online) offline.copyKomgaApi else null
        return if (lookup == null) this
        else LocalRoutingApi(this, local, lookup, device, others, offline.openedFiles?.let(::OpenedBooksApi))
    }

    /** fork (several servers): everything is read from the downloads, those of every server signed in to. */
    private fun KomgaApi.routedOffline(offline: OfflineDependencies, lookup: LocalLibraryLookup?): KomgaApi {
        val together = offline.offlineTogether
        val others = OfflineOtherServers.of(offline)
        if (lookup == null || together == null) return routedLocally(offline, lookup, others)
        return LocalRoutingApi(
            current = this,
            local = offline.localKomgaApi ?: return this,
            lookup = OfflineTogetherLookup(lookup, together),
            device = offline.togetherKomgaApi,
            others = others,
            opened = offline.openedFiles?.let(::OpenedBooksApi),
        )
    }

    /** fork: books opened from other apps, in a database of their own; null where that isn't offered. */
    private fun openedFilesSource(module: (OfflineRepositories) -> OfflineModule?): OpenedFilesSource? {
        if (!offersOpenWith) return null
        return OpenedFilesSource {
            val repositories = checkNotNull(createOpenedFilesRepositories()) { "No place for opened files" }
            checkNotNull(module(repositories)) { "Opened files can't be read here" }.initOpenedFiles()
        }
    }

    /** fork: other apps can have their files opened here. */
    protected open val offersOpenWith: Boolean = false
    protected open suspend fun createOpenedFilesRepositories(): OfflineRepositories? = null

    protected abstract suspend fun createImageDecoder(): KomeliaImageDecoder
    protected abstract suspend fun createReaderImageFactory(
        imageDecoder: KomeliaImageDecoder,
        pipeline: ImageProcessingPipeline,
        settings: ImageReaderSettingsRepository,
        onnxRuntimeUpscaler: KomeliaUpscaler?,
    ): ReaderImageFactory

    protected abstract fun createWindowState(): AppWindowState
    protected abstract fun createCoilContext(): PlatformContext
    protected abstract fun createOnnxRuntimeInstaller(updateClient: UpdateClient): OnnxRuntimeInstaller?
    protected abstract fun createOnnxModelDownloader(updateClient: UpdateClient): OnnxModelDownloader?
    protected abstract fun createOnnxRuntime(): OnnxRuntime?
    protected abstract suspend fun createUpscaler(
        onnxRuntime: OnnxRuntime,
        modelDownloader: OnnxModelDownloader,
        settings: ImageReaderSettingsRepository,
    ): KomeliaUpscaler?

    protected abstract suspend fun createPanelDetector(
        onnxRuntime: OnnxRuntime,
        modelDownloader: OnnxModelDownloader,
        settings: ImageReaderSettingsRepository,
    ): KomeliaPanelDetector?

    protected abstract fun createCoilMemoryCache(): MemoryCache?
    protected abstract fun getReaderCacheDirectory(): Path?

    protected abstract fun createOfflineModule(
        repositories: OfflineRepositories,
        signIn: StateFlow<ServerSignIn?>,
        onlineServerUrl: StateFlow<String>,
        isOffline: StateFlow<Boolean>,
        komgaClientFactory: KomgaClientFactory,
        clientsOf: (serverUrl: String) -> KomgaClientFactory,
    ): OfflineModule?
}

/** Under this name among the app's secrets. */
private const val ARCHIVE_PASSWORDS = "book-passwords"

/** Where they were before it was asked whether to remember them: nobody agreed to those, so they are forgotten. */
private const val UNASKED_PASSWORDS = "cbr-passwords"

/** Where an item's server is, once the offline side is there to tell. */
private class OwnerUrls {
    @kotlin.concurrent.Volatile
    var owners: ItemOwners? = null

    suspend fun ofSeries(id: KomgaSeriesId): String? = owners?.ofSeries(id)?.url
    suspend fun ofBook(id: KomgaBookId): String? = owners?.ofBook(id)?.url
}

/**
 * Events about series, books, reading progress and covers; a server's own matters (its task queue, its sessions) are
 * not. Collection and read-list covers were left out, so one changed on a server that isn't shown stayed old on screen.
 */
private fun isAboutItems(event: KomgaEvent): Boolean = when (event) {
    is KomgaEvent.BookEvent, is KomgaEvent.SeriesEvent,
    is KomgaEvent.ReadProgressEvent, is KomgaEvent.ReadProgressSeriesEvent,
    is KomgaEvent.ThumbnailBookEvent, is KomgaEvent.ThumbnailSeriesEvent,
    is KomgaEvent.ThumbnailCollectionEvent, is KomgaEvent.ThumbnailReadListEvent -> true

    else -> false
}

private const val COVER_CACHE_BYTES = 64 * 1024L * 1024L
private const val LARGE_COVER_CACHE_BYTES = 256 * 1024L * 1024L
