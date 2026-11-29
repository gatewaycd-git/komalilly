// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komelia.offline.user.model.AccountsTogether
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.user.KomgaUserId

/**
 * Offline mode with several servers signed in to: whose downloads are read together. Those of the account read offline
 * and of the account on every other server signed in to; only the first when its own server was logged out of, or when
 * it isn't a server's account (no account, this device).
 */
class OfflineTogether(
    private val servers: OfflineMediaServerRepository,
    private val offlineAccount: suspend () -> KomgaUserId,
    private val accountOn: suspend (OfflineMediaServer) -> KomgaUserId?,
) {
    private val mutableAccounts = MutableStateFlow(OfflineUser.ROOT)

    /** The accounts put together (see [AccountsTogether]), as of the last [refresh]. */
    val accounts: StateFlow<KomgaUserId> = mutableAccounts

    /** The servers signed in to whose downloads are read beside those of the account read offline. */
    suspend fun others(): List<OfflineMediaServer> = othersOf(offlineAccount())

    /** Brings [accounts] up to date; asked before every list, so going offline as someone else takes effect at once. */
    suspend fun refresh() {
        val account = offlineAccount()
        val others = othersOf(account).mapNotNull { accountOn(it) }
        mutableAccounts.value = if (others.isEmpty()) account else AccountsTogether.idOf(listOf(account) + others)
    }

    private suspend fun othersOf(account: KomgaUserId): List<OfflineMediaServer> {
        val signedIn = servers.findAll().filter { it.signedIn }
        val own = servers.findByUserId(account)?.takeIf { it.signedIn } ?: return emptyList()
        return signedIn.filter { it.id != own.id }
    }
}
