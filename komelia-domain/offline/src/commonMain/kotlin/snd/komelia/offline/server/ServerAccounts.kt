// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.flow.first
import snd.komelia.offline.OfflineRepositories
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.AccountsTogether
import snd.komelia.offline.user.model.accountOf
import snd.komga.client.user.KomgaUserId

/** Which account is used on each server signed in to, as far as this device knows. */
class ServerAccounts(
    private val repositories: OfflineRepositories,
    private val connections: ServerConnections,
) {
    /** The account used on a server: the one signed in now, else the one last used offline or signed in there. */
    suspend fun on(server: OfflineMediaServerId): KomgaUserId? {
        val row = repositories.mediaServerRepository.find(server) ?: return null
        val online = connections.all.value[row.url]?.user?.value?.id
        val offline = repositories.offlineSettingsRepository.getUserId().first()
        val accounts = repositories.userRepository.findAll()
        return accounts.accountOf(server, online ?: offline, row.username)?.id
    }

    /**
     * The account signed in on the server shown and the one on every other server, read as one. fork (6 Dec): servers
     * logged out of too: all the device keeps of them is their downloads, which stay readable.
     */
    suspend fun together(
        signIn: ServerSignIn?,
        shownUrl: String,
    ): KomgaUserId {
        // the server shown doesn't answer (step 5): the account used on it, so its items keep their place
        val shown = signIn?.user?.id ?: repositories.mediaServerRepository.findByUrl(shownUrl)
            ?.takeIf { it.signedIn }?.let { on(it.id) }
        val others = repositories.mediaServerRepository.findAll()
            .filter { !LocalDevice.isLocal(it.id) && it.url != (signIn?.url ?: shownUrl) }
            .mapNotNull { server ->
                val answering = connections.all.value[server.url]?.user?.value?.id
                answering ?: on(server.id)
            }
        return AccountsTogether.idOf(listOfNotNull(shown) + others)
    }
}
