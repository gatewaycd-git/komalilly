// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.komgacopy

import snd.komelia.offline.server.model.OfflineMediaServerId
import kotlin.time.Instant

/**
 * How current the device's copy of one Komga server is: when it was last filled from scratch, last caught up with
 * what changed, and last checked for deleted items. Nothing set means the copy hasn't been made yet.
 */
data class KomgaCopyState(
    val serverId: OfflineMediaServerId,
    val fullSyncDate: Instant? = null,
    val catchUpDate: Instant? = null,
    val existenceCheckDate: Instant? = null,
)

interface KomgaCopyStateRepository {
    suspend fun find(serverId: OfflineMediaServerId): KomgaCopyState?
    suspend fun save(state: KomgaCopyState)
    suspend fun deleteAll()

    /** fork: one server's copy is gone (logged out of): the next sign-in makes it afresh. */
    suspend fun delete(serverId: OfflineMediaServerId)
}
