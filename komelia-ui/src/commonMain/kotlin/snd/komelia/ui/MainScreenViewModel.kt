// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.collection.KomgaCollectionId
import snd.komelia.api.ListOwners
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_back_online
import snd.komelia.offline.local.LocalLibraries
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.combine
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.Navigator
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.settings.CommonSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import snd.komelia.ui.heartbeat.GoOnline
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.ui.heartbeat.ServerHeartbeatState
import snd.komelia.ui.heartbeat.ServerMark
import snd.komelia.ui.heartbeat.ServerIssue
import snd.komelia.ui.heartbeat.folderMarks
import snd.komelia.ui.heartbeat.serverMark
import snd.komelia.ui.heartbeat.serverMarks
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.collection.CollectionScreen
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.home.HomeScreen
import snd.komelia.ui.library.LibraryScreen
import snd.komelia.ui.login.LoginScreen
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.readlist.ReadListScreen
import snd.komelia.ui.series.SeriesScreen
import snd.komelia.ui.topbar.NotificationsState
import snd.komelia.ui.topbar.SearchBarState
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.sse.KomgaEvent.BookDeleted
import snd.komga.client.sse.KomgaEvent.CollectionDeleted
import snd.komga.client.sse.KomgaEvent.LibraryDeleted
import snd.komga.client.sse.KomgaEvent.ReadListDeleted
import snd.komga.client.sse.KomgaEvent.SeriesDeleted
import snd.komga.client.sse.KomgaEvent.TaskQueueStatus
import snd.komelia.offline.local.LocalFolderWatch
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.sync.MissingDownloads
import snd.komelia.ui.heartbeat.MissingDownload
import snd.komelia.ui.heartbeat.MissingDownloadsState
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnections
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.remembered.RememberedSignInCheck
import snd.komelia.ui.library.LibraryChoice
import snd.komelia.ui.library.libraryScreen
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import snd.komelia.ui.library.librariesWithNothingHere

private val logger = KotlinLogging.logger("snd.komelia.ui.MainScreenViewModel")

class MainScreenViewModel(
    private val libraryApi: KomgaLibraryApi,
    private val appNotifications: AppNotifications,
    private val komgaEvents: SharedFlow<KomgaEvent>,
    private val screenReloadFlow: MutableSharedFlow<Unit>,
    private val offlineSettingsRepository: OfflineSettingsRepository?,
    private val taskEmitter: OfflineTaskEmitter?,
    private val serverHeartbeat: ServerHeartbeat?,
    private val heartbeatActions: ServerHeartbeatState?,
    /** The server is down and pages show the downloaded data (see AppModule). */
    val showingDownloads: StateFlow<Boolean>,
    /** The api pages currently read through; changes when switching between the server and downloads. */
    private val dataSource: Flow<Any>,
    val searchBarState: SearchBarState,
    val notificationsState: NotificationsState,
    val libraries: StateFlow<List<KomgaLibrary>>,
    private val settingsRepository: CommonSettingsRepository,
    /** fork: local libraries, for the library menu's Local/Komga headings and "+ Add local library" */
    val localLibraries: LocalLibraries? = null,
    /** fork: whether this device has data from any Komga server (not just its own local libraries) */
    private val hasKomgaServer: suspend () -> Boolean = { true },
    /** fork (several servers, step 1): the servers known here, for the shown one's name and colour */
    savedServers: SavedServers? = null,
    serverUrl: Flow<String> = flowOf(""),
    /** fork (several servers, step 4): which server each library is on, and how the servers are doing */
    itemOwners: ItemOwners? = null,
    serverConnections: ServerConnections? = null,
    /** fork (several servers, step 6): before the sign-in form opens (see KomgaAuthenticationState.leaveForSignIn) */
    private val leaveForSignIn: () -> Unit = {},
    /** fork (several servers, step 7): which server collections and read lists are on */
    private val listOwners: ListOwners? = null,
    /** fork: the libraries with books on this device */
    private val librariesWithDownloads: suspend () -> Set<KomgaLibraryId> = { emptySet() },
    /** fork: asks the server in the background when the app opened with what it remembered from the last time */
    private val rememberedSignInCheck: RememberedSignInCheck? = null,
    /** fork (11 Dec): tells which folders on the device can't be found */
    private val folderWatch: LocalFolderWatch? = null,
    /** fork (12 Dec): downloaded books whose file is gone, and what the dialog says of one */
    missingDownloads: MissingDownloads? = null,
    missingDownloadDetails: suspend (OfflineBook) -> MissingDownload = { MissingDownload(it, it.name, "") },
) : ScreenModel {
    /** The dialog for downloaded books that can't be found, opened from the bud's card. */
    val missingDownloads: MissingDownloadsState? = if (missingDownloads == null) null else MissingDownloadsState(
        downloads = missingDownloads,
        details = missingDownloadDetails,
        downloadAgain = { taskEmitter?.downloadBook(it) },
        lookAgain = { folderWatch?.wake() },
        notifications = appNotifications,
        scope = screenModelScope,
    )

    /** fork (several servers, step 1): the address of the server shown, and its name and colour if it has them. */
    val serverUrl: StateFlow<String> = serverUrl.stateIn(screenModelScope, SharingStarted.Eagerly, "")
    val currentServer: StateFlow<OfflineMediaServer?> =
        combine(savedServers?.all ?: flowOf(emptyList()), this.serverUrl) { all, url ->
            all.firstOrNull { it.url == url }
        }
            .stateIn(screenModelScope, SharingStarted.Eagerly, null)

    /** The other servers' libraries, with their server (those of the server shown aren't in it). */
    val otherServers: StateFlow<Map<KomgaLibraryId, OfflineMediaServer>> =
        combine(libraries, savedServers?.all ?: flowOf(emptyList()), this.serverUrl) { all, _, shown ->
            all.mapNotNull { library ->
                itemOwners?.ofLibrary(library.id)
                    // logged out of too: its downloads are listed with its name and colour
                    ?.takeIf { it.url != shown }
                    ?.let { library.id to it }
            }.toMap()
        }.stateIn(screenModelScope, SharingStarted.Eagerly, emptyMap())

    /** The server shown refuses the sign-in: it has to be renewed. */
    val shownNeedsSignIn: StateFlow<Boolean> =
        (serverHeartbeat?.state?.map { it.signInNeeded } ?: flowOf(false))
            .stateIn(screenModelScope, SharingStarted.Eagerly, false)

    private val savedServerStates: StateFlow<List<OfflineMediaServer>> =
        savedServers?.all ?: MutableStateFlow(emptyList())

    /**
     * "Sign in again" beside a server's name in the desktop sidebar, and on the bud's card. A server not among the
     * saved ones (none should be) still opens the form, with its address filled in.
     */
    fun signInAgainTo(url: String) =
        signInAgain(savedServerStates.value.firstOrNull { it.url == url } ?: OfflineMediaServer(url = url))

    private fun signInAgain(server: OfflineMediaServer?) {
        if (server == null) return
        val root = navigator.parent ?: return
        leaveForSignIn()
        root.replaceAll(LoginScreen(addingServer = true, signInTo = server))
    }

    /** "Try again" on the bar: every server is asked now, and missing folders are looked for. */
    val askServersAgain: () -> Unit = {
        folderWatch?.wake()
        serverConnections?.wake()
        serverHeartbeat?.wake()
    }

    /** How the servers that aren't shown are doing, by address, where there is something to say. */
    val serverTroubles: StateFlow<Map<String, ServerConnection.Trouble>> =
        (serverConnections?.troubles ?: flowOf(emptyMap()))
            .stateIn(screenModelScope, SharingStarted.Eagerly, emptyMap())

    /** The desktop sidebar's: [serverTroubles] and the server shown, by address; none in offline mode. */
    val sidebarTroubles: StateFlow<Map<String, ServerConnection.Trouble>> = combine(
        serverTroubles,
        this.serverUrl,
        serverHeartbeat?.state?.map { it.serverDown } ?: flowOf(false),
        shownNeedsSignIn,
        offlineSettingsRepository?.getOfflineMode() ?: flowOf(false),
    ) { others, shown, shownDown, shownSignIn, offline ->
        when {
            offline -> emptyMap()
            shown.isBlank() -> others
            shownSignIn -> others + (shown to ServerConnection.Trouble.SIGN_IN_AGAIN)
            shownDown -> others + (shown to ServerConnection.Trouble.NOT_ANSWERING)
            else -> others
        }
    }.stateIn(screenModelScope, SharingStarted.Eagerly, emptyMap())

    /** fork: the bud's marks, one per server with something going on (see [serverMarks]) or folder missing. */
    val serverMarks: StateFlow<List<ServerMark>> = combine(
        this.serverUrl,
        serverHeartbeat?.state ?: flowOf(null),
        combine(
            serverTroubles,
            serverConnections?.slowServers ?: flowOf(emptySet()),
            serverConnections?.unsureServers ?: flowOf(emptySet()),
        ) { troubles, slow, unsure -> Triple(troubles, slow, unsure) },
        savedServerStates,
        offlineSettingsRepository?.getOfflineMode() ?: flowOf(false),
    ) { shown, state, (others, slow, unsure), saved, offline ->
        serverMarks(shown, state, others, saved, offline, slow, unsure)
    }
        .combine(folderWatch?.troubles ?: flowOf(emptyList())) { servers, folders -> servers + folderMarks(folders) }
        .distinctUntilChanged()
        .stateIn(screenModelScope, SharingStarted.Eagerly, emptyList())

    /** The desktop sidebar: whether it is shown (in a wide window), and what is folded in it. */
    val sidebarOpen = settingsRepository.getSidebarOpen()
    val sidebarFolded = settingsRepository.getSidebarFolded()
        .stateIn(screenModelScope, SharingStarted.Eagerly, emptySet())

    fun setSidebarOpen(open: Boolean) {
        screenModelScope.launch { settingsRepository.putSidebarOpen(open) }
    }

    fun toggleSidebarFold(key: String) {
        val folded = sidebarFolded.value
        screenModelScope.launch {
            settingsRepository.putSidebarFolded(if (key in folded) folded - key else folded + key)
        }
    }

    /** fork (several servers, step 7): the servers signed in to, those you're an admin on, and whose each list is. */
    val signedInServers: StateFlow<List<OfflineMediaServer>> =
        (savedServers?.all ?: flowOf(emptyList())).map { all -> all.filter { it.signedIn } }
            .stateIn(screenModelScope, SharingStarted.Eagerly, emptyList())
    val adminServers: StateFlow<Set<String>> =
        (serverConnections?.accounts?.map { all -> all.filterValues { it.roleAdmin() }.keys } ?: flowOf(emptySet()))
            .stateIn(screenModelScope, SharingStarted.Eagerly, emptySet())
    val collectionServers: StateFlow<Map<KomgaCollectionId, String>> =
        listOwners?.collections ?: MutableStateFlow(emptyMap())
    val readListServers: StateFlow<Map<KomgaReadListId, String>> =
        listOwners?.readLists ?: MutableStateFlow(emptyMap())

    /** How each local library is marked: its own look, or its folder of libraries'. */
    val localLooks: StateFlow<Map<KomgaLibraryId, LocalLibraries.Look>> =
        localLibraries?.looks ?: MutableStateFlow(emptyMap())

    /**
     * fork (19 Dec): the folder [id] chosen again after the system's leave to read it was gone; the bud's mark goes as
     * soon as the folders are looked at again, now.
     */
    suspend fun chooseFolderAgain(id: String, folder: PlatformFile): LocalLibraries.ChosenAgain {
        val result = localLibraries?.chooseAgain(id, folder) ?: LocalLibraries.ChosenAgain.Gone
        folderWatch?.wake()
        return result
    }

    val localLibraryIds: StateFlow<Set<KomgaLibraryId>> = localLibraries?.libraryIds ?: MutableStateFlow(emptySet())
    /** Greyed in the sidebar and the library menu; looked up again when books come or go while a server is down. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val nothingHere: StateFlow<Set<KomgaLibraryId>> = combine(
        sidebarTroubles,
        libraries,
        otherServers,
        localLibraryIds,
        komgaEvents.filter { it is KomgaEvent.BookEvent }.map { }.onStart { emit(Unit) },
    ) { troubles, all, others, local, _ ->
        val shown = this.serverUrl.value
        troubles to all.map { it.id }.filter { it !in local }.associateWith { others[it]?.url ?: shown }
    }.conflate().mapLatest { (troubles, servers) ->
        if (ServerConnection.Trouble.NOT_ANSWERING !in troubles.values) emptySet()
        else librariesWithNothingHere(servers, troubles, downloadedLibraries())
    }.stateIn(screenModelScope, SharingStarted.Eagerly, emptySet())

    /** All of them when the database can't be read: greying is only a hint, and a wrong one is worse than none. */
    private suspend fun downloadedLibraries(): Set<KomgaLibraryId> = try {
        librariesWithDownloads()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(e) { "couldn't look up which libraries have downloads" }
        libraries.value.map { it.id }.toSet()
    }

    val addLocalLibraryInMenu = settingsRepository.getAddLocalLibraryInMenu()
        .stateIn(screenModelScope, SharingStarted.Eagerly, false)


    val isOffline = offlineSettingsRepository?.getOfflineMode()
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, false)
        ?: MutableStateFlow(false)

    /**
     * fork: the app went offline by itself as it started: the shown server's mark, for the bud's message to say so
     * once ("Can't reach Heather · showing your downloads"); null otherwise.
     */
    val startupOfflineMark: StateFlow<ServerMark?> = combine(
        serverHeartbeat?.announcesStartupOffline ?: flowOf(false),
        isOffline,
        this.serverUrl,
        savedServerStates,
    ) { announce, offline, url, saved ->
        if (announce && offline && url.isNotBlank()) serverMark(url, ServerIssue.UNREACHABLE, saved, shown = true)
        else null
    }.stateIn(screenModelScope, SharingStarted.Eagerly, null)

    fun startupOfflineAnnounced() {
        serverHeartbeat?.startupOfflineAnnounced()
    }

    /**
     * fork: offline with a Komga server to go back to: the "Offline · Go online" bar. Started with only local
     * libraries ("Add a local library" on the welcome screen) there is no server, and Go online only said
     * "Server still unreachable"; a server is added in Settings > Accounts & libraries instead.
     */
    val showGoOnline: StateFlow<Boolean> = isOffline
        .map { offline -> offline && hasKomgaServer() }
        .stateIn(screenModelScope, SharingStarted.Eagerly, false)

    /** Latest heartbeat result, for display only; null when unknown. */
    val serverReachable: StateFlow<Boolean?> = serverHeartbeat?.state?.map { it.serverReachable }
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, null)
        ?: MutableStateFlow(null)

    /** Online, and the server has been unreachable past the timeout (even if the dialog was dismissed). */
    val serverDown: StateFlow<Boolean> = serverHeartbeat?.state?.map { it.serverDown }
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, false)
        ?: MutableStateFlow(false)

    /** Online, a server check failed and the app is retrying (before the timeout turns it into [serverDown]). */
    val reconnecting: StateFlow<Boolean> = serverHeartbeat?.state?.map { it.reconnecting }
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, false)
        ?: MutableStateFlow(false)

    /**
     * Whether books from this server were downloaded, checked while the server isn't answering: "Go offline"
     * can be offered, and the reconnecting hint can say the app will switch to the downloads.
     */
    val canGoOffline: StateFlow<Boolean> = serverHeartbeat?.state
        ?.map { it.serverDown || it.reconnecting }
        ?.distinctUntilChanged()
        ?.map { troubled -> troubled && heartbeatActions?.findOfflineUser() != null }
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, false)
        ?: MutableStateFlow(false)

    /** "Go offline automatically": after the retry phase the app switches to the downloads by itself. */
    val autoOffline: StateFlow<Boolean> = offlineSettingsRepository?.getAutoOfflineOnStartup()
        ?.stateIn(screenModelScope, SharingStarted.Eagerly, true)
        ?: MutableStateFlow(false)

    // fork: Home and Browse each have their own libraries, remembered across restarts. Stored as LibraryChoice does,
    // "" for all libraries; null for Browse means nothing was picked yet (it opens on the first library).
    val homeLibrary = MutableStateFlow<String?>(null)
    private val browseLibrary = MutableStateFlow<String?>(null)

    /** The stored choices were read; the pages wait for this so Home loads once, for the right library. */
    val libraryChoiceLoaded = MutableStateFlow(false)

    /** The library button is only on Home and Browse follows Home's library (the default). */
    val libraryButtonHomeOnly = settingsRepository.getLibraryButtonHomeOnly()
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)

    init {
        screenModelScope.launch {
            homeLibrary.value = settingsRepository.getHomeLibrary().first()
            browseLibrary.value = settingsRepository.getBrowseLibrary().first()
            libraryChoiceLoaded.value = true
        }
    }

    /** A stored choice as the libraries that still exist: none named is all libraries. */
    fun existingLibraries(stored: String?, libraries: List<KomgaLibrary>): List<KomgaLibraryId> =
        LibraryChoice.read(stored, libraries.map { it.id })

    fun selectHomeLibraries(ids: List<KomgaLibraryId>) = selectLibraries(ids, home = true)
    fun selectBrowseLibraries(ids: List<KomgaLibraryId>) = selectLibraries(ids, home = false)

    /** fork: "Choose several libraries" in the library menu. */
    val chooseSeveral = settingsRepository.getChooseSeveralLibraries()
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)
    fun setChooseSeveral(several: Boolean) {
        screenModelScope.launch { settingsRepository.putChooseSeveralLibraries(several) }
    }

    private fun selectLibraries(ids: List<KomgaLibraryId>, home: Boolean) {
        val stored = LibraryChoice.stored(ids)
        val linked = libraryButtonHomeOnly.value
        if (home || linked) homeLibrary.value = stored
        if (!home || linked) browseLibrary.value = stored
        screenModelScope.launch {
            if (home || linked) settingsRepository.putHomeLibrary(stored)
            if (!home || linked) settingsRepository.putBrowseLibrary(stored)
        }
    }

    /**
     * Browse's screen: the library last picked there (or all libraries, if that was picked); the server's first
     * library when nothing was picked yet or the picked one is gone. Unless "Separate library selectors" is on, it is
     * Home's library.
     */
    fun browseScreen(): LibraryScreen {
        val libraries = libraries.value
        if (libraryButtonHomeOnly.value) return libraryScreen(existingLibraries(homeLibrary.value, libraries))
        val stored = browseLibrary.value
        if (stored != null && stored.isEmpty()) return LibraryScreen(null)
        val chosen = existingLibraries(stored, libraries)
        return libraryScreen(chosen.ifEmpty { listOfNotNull(libraries.firstOrNull()?.id) })
    }

    private val navigatorFlow = MutableStateFlow<Navigator?>(null)
    private val navigator
        get() = navigatorFlow.value ?: error("main screen navigator is not initialized")

    // fork: the Go online steps (tested in GoOnlineTest). The login screen waits for the main screen's navigator:
    // the automatic return can fire before it is set, which used to throw "navigator is not initialized"
    private val goOnlineSteps = GoOnline(
        checkServer = serverHeartbeat?.let { heartbeat -> heartbeat::checkNow },
        setOfflineMode = { offline -> requireNotNull(offlineSettingsRepository).putOfflineMode(offline) },
        notify = { notice ->
            when (notice) {
                // fork: beside Go online, for a while: a toast covered the Offline bar and its Go online button
                GoOnline.Notice.STILL_UNREACHABLE -> showStillUnreachable()
                GoOnline.Notice.BACK_ONLINE ->
                    appNotifications.add(AppNotification.Normal(getString(Res.string.offline_back_online)))
            }
        },
        openLogin = { navigatorFlow.filterNotNull().first().parent?.replaceAll(LoginScreen()) },
    )

    /** fork: the latest "Go online" found the server still not answering; shown beside the button for a while. */
    val stillUnreachable = MutableStateFlow(false)
    private var stillUnreachableJob: Job? = null

    private fun showStillUnreachable() {
        stillUnreachableJob?.cancel()
        stillUnreachable.value = true
        stillUnreachableJob = screenModelScope.launch {
            delay(STILL_UNREACHABLE_SHOWN)
            stillUnreachable.value = false
        }
    }

    /** A manual "Go online" check is running. */
    val isCheckingServer: StateFlow<Boolean> = goOnlineSteps.isChecking

    fun initialize(navigator: Navigator) {
        this.navigatorFlow.value = navigator
    }

    init {
        screenModelScope.launch { startEventListener() }
        rememberedSignInCheck?.let { check -> screenModelScope.launch { check.run() } }
        // the server went down (or came back) and pages switched data source: refresh the visible page.
        // Keyed on the api itself, not the flag, so the reload never races ahead of the switch.
        screenModelScope.launch {
            dataSource.distinctUntilChanged().drop(1).collect { onScreenReload() }
        }
        // fork: the app went offline by itself at start-up (no network yet, e.g. right after the device woke up):
        // go back online as soon as the server answers. Offline mode the user chose stays.
        val heartbeat = serverHeartbeat
        if (heartbeat != null) screenModelScope.launch {
            combine(isOffline, heartbeat.returnsOnlineByItself, serverReachable) { offline, returns, reachable ->
                offline && returns && reachable == true
            }.distinctUntilChanged().filter { it }.collect { goOnline(automatic = true) }
        }
    }

    val komgaTaskQueueStatus = MutableStateFlow<TaskQueueStatus?>(null)

    val navBarState = DrawerState(DrawerValue.Closed)

    /** fork: kept here, so a book read or Settings opened in between doesn't empty it. */
    val pageHistory = PageHistory()

    suspend fun toggleNavBar() {
        if (navBarState.currentValue == DrawerValue.Closed) navBarState.open()
        else navBarState.close()
    }

    fun getLibraryActions(): LibraryMenuActions {
        return LibraryMenuActions(libraryApi, appNotifications, taskEmitter, screenModelScope)
    }

    fun onScreenReload() {
        screenReloadFlow.tryEmit(Unit)
    }

    /**
     * Manual "Go online": pings the server once first and stays offline (with a notice) if it doesn't answer,
     * so a failed attempt never bounces the user to the login screen. Ignored while a check is running.
     */
    fun goOnline(automatic: Boolean = false) {
        if (isCheckingServer.value) return
        screenModelScope.launch { goOnlineSteps.run(automatic) }
    }

    /** The server-down bar with "Go offline automatically" off: show the Go offline / Keep waiting dialog again. */
    fun showOfflineOffer() {
        heartbeatActions?.showOfflineOffer()
    }

    fun goOffline() {
        val actions = heartbeatActions ?: return
        val rootNavigator = navigator.parent ?: return
        screenModelScope.launch { actions.goOffline(rootNavigator) }
    }

    //Assuming that delete events come from bottom (book->series->library)
    //this should switch screens in correct order in case of a library or series delete
    private suspend fun startEventListener() {
        komgaEvents.collect { event ->
            if (event is TaskQueueStatus) {
                komgaTaskQueueStatus.value = event
                return@collect
            }
            // fork: a deletion before the main screen's navigator is set has no page to leave (it threw, and the
            // listener stopped for good: later deletions left their pages open). One that fails is logged and the
            // next is still handled
            val navigator = navigatorFlow.value ?: return@collect
            try {
                when (event) {
                    is BookDeleted -> onBookDeletedEvent(navigator, event)
                    is SeriesDeleted -> onSeriesDeleted(navigator, event)
                    is LibraryDeleted -> onLibraryDeleted(navigator, event)
                    is CollectionDeleted -> onCollectionDeleted(navigator, event)
                    is ReadListDeleted -> onReadListDeleted(navigator, event)
                    else -> {}
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "couldn't leave the page of a deleted ${event::class.simpleName}" }
            }
        }
    }

    private fun onBookDeletedEvent(navigator: Navigator, event: BookDeleted) {
        pageHistory.forget { it is BookScreen && it.bookId == event.bookId }
        val lastScreen = navigator.lastItem
        if (lastScreen is BookScreen && lastScreen.bookId == event.bookId)
            navigator.replaceAll(SeriesScreen(event.seriesId))
    }

    private fun onSeriesDeleted(navigator: Navigator, event: SeriesDeleted) {
        // fork: only the series deleted; any series page was left for any series deleted (Komelia's)
        val seriesOpen = when (val lastScreen = navigator.lastItem) {
            is SeriesScreen -> lastScreen.seriesId
            is OneshotScreen -> lastScreen.seriesId
            else -> null
        }
        pageHistory.forget {
            it is SeriesScreen && it.seriesId == event.seriesId || it is OneshotScreen && it.seriesId == event.seriesId
        }
        if (seriesOpen == event.seriesId) navigator.replaceAll(LibraryScreen(event.libraryId))
    }

    private fun onLibraryDeleted(navigator: Navigator, event: LibraryDeleted) {
        pageHistory.forget { it is LibraryScreen && it.libraryId == event.libraryId }
        val lastScreen = navigator.lastItem
        if (lastScreen is LibraryScreen && lastScreen.libraryId == event.libraryId)
            navigator.replaceAll(HomeScreen())
    }

    private fun onCollectionDeleted(navigator: Navigator, event: CollectionDeleted) {
        pageHistory.forget { it is CollectionScreen && it.collectionId == event.collectionId }
        val lastScreen = navigator.lastItem
        if (lastScreen is CollectionScreen && lastScreen.collectionId == event.collectionId) {
            val success = navigator.popUntil { it is LibraryScreen }
            if (!success && navigator.lastItem !is LibraryScreen) navigator.replaceAll(HomeScreen())
        }
    }

    private fun onReadListDeleted(navigator: Navigator, event: ReadListDeleted) {
        pageHistory.forget { it is ReadListScreen && it.readListId == event.readListId }
        val lastScreen = navigator.lastItem
        if (lastScreen is ReadListScreen && lastScreen.readListId == event.readListId) {
            val success = navigator.popUntil { it is LibraryScreen }
            if (!success && navigator.lastItem !is LibraryScreen) navigator.replaceAll(HomeScreen())
        }
    }

    override fun onDispose() {
        notificationsState.onDispose()
    }
}

/** fork: how long "still unreachable" stays beside Go online. */
private val STILL_UNREACHABLE_SHOWN = 8.seconds
