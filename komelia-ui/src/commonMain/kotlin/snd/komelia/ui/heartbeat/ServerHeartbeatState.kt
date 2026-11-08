package snd.komelia.ui.heartbeat

import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.login.LoginScreen

/** Actions behind the server heartbeat dialogs: switching between online and offline mode. */
class ServerHeartbeatState(
    private val heartbeat: ServerHeartbeat,
    private val settingsRepository: CommonSettingsRepository,
    private val offlineSettingsRepository: OfflineSettingsRepository,
    private val offlineUserRepository: OfflineUserRepository,
    private val offlineServerRepository: OfflineMediaServerRepository,
    private val authState: KomgaAuthenticationState,
    private val notifications: AppNotifications,
) {
    val state: StateFlow<HeartbeatState> = heartbeat.state

    /** The offline user for the current server, if books from it were downloaded. */
    suspend fun findOfflineUser(): OfflineUser? {
        val url = settingsRepository.getServerUrl().first()
        val server = offlineServerRepository.findByUrl(url) ?: return null
        return offlineUserRepository.findAll().firstOrNull { it.serverId == server.id }
    }

    suspend fun goOffline(navigator: Navigator) {
        notifications.runCatchingToNotifications {
            val user = findOfflineUser() ?: return@runCatchingToNotifications
            heartbeat.dismissUnreachable()
            offlineSettingsRepository.putUserId(user.id)
            offlineSettingsRepository.putOfflineMode(true)
            heartbeat.markAutoOffline()
            authState.reset()
            // the login screen logs in as the offline user, like the offline user switch in settings
            navigator.replaceAll(LoginScreen())
        }
    }

    suspend fun goOnline(navigator: Navigator) {
        notifications.runCatchingToNotifications {
            heartbeat.dismissServerBack()
            offlineSettingsRepository.putOfflineMode(false)
            navigator.replaceAll(LoginScreen())
        }
    }

    fun keepWaiting() = heartbeat.dismissUnreachable()

    fun stayOffline() = heartbeat.dismissServerBack()
}
