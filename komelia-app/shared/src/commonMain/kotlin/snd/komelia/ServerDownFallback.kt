// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.user.model.accountOf
import snd.komga.client.user.KomgaUser

/** Sets [fallback] while the server shown can't be used and its downloads are read instead. */
internal fun followServerDown(
    heartbeat: ServerHeartbeat,
    repositories: OfflineRepositories,
    othersAnswer: Flow<Boolean>,
    serverUrl: StateFlow<String>,
    signedIn: StateFlow<KomgaUser?>,
    fallback: MutableStateFlow<Boolean>,
): Flow<Boolean> {
    // only with "Go offline automatically" on; with it off the user is offered "Go offline" instead
    return heartbeat.state.map { it.serverDown }
        .combine(repositories.offlineSettingsRepository.getAutoOfflineOnStartup()) { down, auto ->
            down to auto
        }
        // fork (several servers, step 5): with another server answering the app just goes on
        .combine(othersAnswer) { (down, auto), othersAnswer -> down && (auto || othersAnswer) }
        // ... and with the sign-in refused, what's on the device is shown until it's renewed
        .combine(heartbeat.state.map { it.signInNeeded }) { down, signIn -> down || signIn }
        .distinctUntilChanged()
        .onEach { down ->
            if (!down) {
                fallback.value = false
                return@onEach
            }
            // the offline api shows the selected offline user's data: select this account's
            val server = repositories.mediaServerRepository.findByUrl(serverUrl.value)
            // the account signed in now, else another of this server's (two people sharing a device and
            // a server used to get whichever account was stored first, with that account's progress)
            val account = signedIn.value?.id
            val user = server?.let { s ->
                repositories.userRepository.findAll().accountOf(s.id, account)
            } ?: return@onEach // nothing downloaded from this server: nothing to fall back to
            repositories.offlineSettingsRepository.putUserId(user.id)
            fallback.value = true
        }
}
