// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline

import snd.komelia.offline.local.KeptLibraries
import snd.komelia.offline.sync.DownloadsMover
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.offline.komgacopy.KomgaCopyDropAction
import snd.komelia.offline.komgacopy.KomgaCopySync
import kotlinx.coroutines.flow.first
import snd.komelia.settings.CommonSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.Navigator
import coil3.PlatformContext
import kotlinx.coroutines.flow.SharedFlow
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.offline.server.actions.MediaServerDeleteAction
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.user.actions.UserDeleteAction
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.ui.settings.offline.downloads.OfflineDownloadsState
import snd.komelia.ui.settings.offline.logs.OfflineLogsState
import snd.komelia.ui.settings.offline.users.OfflineUsersState

class OfflineSettingsViewModel(
    private val authState: KomgaAuthenticationState,
    private val appNotifications: AppNotifications,
    private val offlineSettingsRepository: OfflineSettingsRepository,
    private val userRepository: OfflineUserRepository,
    private val serverRepository: OfflineMediaServerRepository,
    private val logJournalRepository: LogJournalRepository,
    private val serverDeleteAction: MediaServerDeleteAction,
    private val userDeleteAction: UserDeleteAction,
    private val platformContext: PlatformContext,

    private val taskEmitter: OfflineTaskEmitter,
    private val downloadEvents: SharedFlow<DownloadEvent>,
    private val downloadsMover: DownloadsMover,
    private val komgaCopyDropAction: KomgaCopyDropAction,
    private val komgaCopySync: KomgaCopySync?,
    /** fork (several servers): of every server that answers */
    private val makeKomgaCopies: () -> Unit,
    /** fork: Go online asks the server first */
    private val serverHeartbeat: ServerHeartbeat?,
    private val settingsRepository: CommonSettingsRepository,
    /** fork (6 Dec): a new download location is checked against the local libraries */
    private val keptLibraries: KeptLibraries? = null,
) : ScreenModel {
    /** How far a copy being made is (null when none is). */
    val komgaCopyProgress = komgaCopySync?.progress

    /** fork: "Keep more covers": a 256 MB cover cache instead of 64 MB, used from the next start (off by default) */
    val largeCoverCache = settingsRepository.getLargeCoverCache()
        .stateIn(screenModelScope, SharingStarted.Eagerly, false)

    fun onLargeCoverCacheChange(large: Boolean) = appNotifications.runCatchingToNotifications(screenModelScope) {
        settingsRepository.putLargeCoverCache(large)
    }

    /** fork: "Keep a copy of the Komga library list" (on by default) */
    val komgaCopyEnabled = offlineSettingsRepository.getKomgaCopyEnabled()
        .stateIn(screenModelScope, SharingStarted.Eagerly, true)

    /** Turning the copy off drops it at once (downloads stay). */
    fun onKomgaCopyChange(enabled: Boolean) = appNotifications.runCatchingToNotifications(screenModelScope) {
        offlineSettingsRepository.putKomgaCopyEnabled(enabled)
        if (!enabled) {
            komgaCopyDropAction.execute()
        } else if (!offlineSettingsRepository.getOfflineMode().first()) {
            // offline, the copy is made on the next sync with the server
            makeKomgaCopies()
        }
    }

    val usersState = OfflineUsersState(
        authState = authState,
        appNotifications = appNotifications,
        offlineSettingsRepository = offlineSettingsRepository,
        userRepository = userRepository,
        serverRepository = serverRepository,
        coroutineScope = screenModelScope,
        userDeleteAction = userDeleteAction,
        serverDeleteAction = serverDeleteAction,
        checkServer = serverHeartbeat?.let { heartbeat -> heartbeat::checkNow },
    )

    val logsState = OfflineLogsState(
        logJournalRepository = logJournalRepository,
        coroutineScope = screenModelScope,
    )
    val downloadsSate = OfflineDownloadsState(
        downloadEvents = downloadEvents,
        taskEmitter = taskEmitter,
        settingsRepository = offlineSettingsRepository,
        platformContext = platformContext,
        coroutineScope = screenModelScope,
        downloadsMover = downloadsMover,
        keptLibraries = keptLibraries,
    )

    suspend fun initialize(navigator: Navigator) {
        usersState.initialize(navigator)
        logsState.initialize()
    }
}