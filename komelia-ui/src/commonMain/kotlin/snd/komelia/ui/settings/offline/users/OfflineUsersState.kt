// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.users

import cafe.adriel.voyager.navigator.Navigator
import snd.komelia.offline.local.LocalDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_server_still_unreachable
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.offline.server.actions.MediaServerDeleteAction
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.actions.UserDeleteAction
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.offline.user.repository.OfflineUserRepository
import snd.komelia.ui.heartbeat.GoOnline
import snd.komelia.ui.login.LoginScreen
import snd.komga.client.user.KomgaUserId

class OfflineUsersState(
    private val authState: KomgaAuthenticationState,
    private val appNotifications: AppNotifications,
    private val offlineSettingsRepository: OfflineSettingsRepository,
    private val userRepository: OfflineUserRepository,
    private val serverRepository: OfflineMediaServerRepository,

    private val userDeleteAction: UserDeleteAction,
    private val serverDeleteAction: MediaServerDeleteAction,

    private val coroutineScope: CoroutineScope,
    /** Pings the server once; null when there is no heartbeat (the check is skipped). */
    private val checkServer: (suspend () -> Boolean)? = null,
) {

    val isOffline = offlineSettingsRepository.getOfflineMode()
    val offlineUsers = MutableStateFlow<Map<OfflineMediaServer, List<OfflineUser>>>(emptyMap())
    val currentUser = authState.authenticatedUser
    val onlineServerUrl = authState.serverUrl

    /** fork: the signed-in account has data on this device, so it can read offline (the Offline mode switch). */
    val canGoOffline = combine(offlineUsers, currentUser) { servers, user ->
        user != null && servers.values.flatten().any { it.id == user.id }
    }

    /**
     * fork: anything stored besides the signed-in account (other accounts, other servers): only then is there a
     * list of accounts on this device to manage.
     */
    val othersStored = combine(offlineUsers, currentUser) { servers, user ->
        servers.size > 1 || servers.values.flatten().any { it.id != user?.id }
    }

    /** fork: Account > Offline mode: on reads this account's data on the device; off is Go online (checked). */
    fun setOffline(offline: Boolean) {
        val user = currentUser.value ?: return
        if (offline) loginAs(user.id) else goOnline()
    }

    private val navigator = MutableStateFlow<Navigator?>(null)

    suspend fun initialize(navigator: Navigator) {
        this.navigator.value = navigator
        loadServers()
    }

    // fork: the same steps as the main screen's Go online: the server is asked first, and if it doesn't answer the
    // app stays offline with a notice (this button used to drop you on the sign-in screen with the server down)
    private val goOnlineSteps = GoOnline(
        checkServer = checkServer,
        setOfflineMode = { offline -> offlineSettingsRepository.putOfflineMode(offline) },
        notify = {
            appNotifications.add(AppNotification.Normal(getString(Res.string.offline_server_still_unreachable)))
        },
        openLogin = {
            authState.reset()
            navigator.value?.let { navigator ->
                val rootNavigator = navigator.parent ?: navigator
                rootNavigator.replaceAll(LoginScreen())
            }
        },
    )

    fun goOnline() {
        coroutineScope.launch { goOnlineSteps.run(automatic = false) }
    }

    private suspend fun loadServers() {
        val servers = serverRepository.findAll().filterNot { LocalDevice.isLocal(it.id) } // not a server to sign in to
        val users = servers.associateWith { userRepository.findAllByServer(it.id) }
        offlineUsers.value = users
    }

    fun loginAs(userId: KomgaUserId) {
        appNotifications.runCatchingToNotifications(coroutineScope) {

            if (userId == OfflineUser.ROOT) {
                offlineSettingsRepository.putUserId(OfflineUser.ROOT)
            } else {
                val offlineUser = userRepository.get(userId)
                offlineSettingsRepository.putUserId(offlineUser.id)
            }

            offlineSettingsRepository.putOfflineMode(true)

            authState.reset()
            navigator.value?.let { navigator ->
                val rootNavigator = navigator.parent ?: navigator
                rootNavigator.replaceAll(LoginScreen())
            }
        }
    }

    // fork: a failure shows as a message; uncaught, it closed the app
    fun onServerDelete(serverId: OfflineMediaServerId) {
        appNotifications.runCatchingToNotifications(coroutineScope) {
            serverDeleteAction.execute(serverId)
            loadServers()
        }
    }

    fun onUserDelete(userId: KomgaUserId) {
        appNotifications.runCatchingToNotifications(coroutineScope) {
            userDeleteAction.execute(userId)
            loadServers()
        }
    }
}