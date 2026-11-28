// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.jdbc.Query
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.or
import snd.komelia.db.offline.tables.OfflineLibraryTable
import snd.komelia.db.offline.tables.OfflineUserTable
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.user.model.AccountsTogether
import snd.komga.client.user.KomgaUserId

/**
 * Whose reading progress a list read as [userId] shows: that user's, and, for the books of local libraries, this
 * device's user's (local libraries keep their progress under it whoever is signed in to Komga). A book belongs to
 * one library, so at most one of them ever has progress for it: with several accounts read together, the one on its
 * own server.
 */
internal fun progressOwners(userId: KomgaUserId): List<String> =
    (AccountsTogether.accountsIn(userId) + LocalDevice.USER_ID).map { it.value }.distinct()

/**
 * The libraries a list read as [userId] covers: those of the user's server (its downloads and the Komga copy) and
 * this device's local libraries, not other servers' downloads. Several accounts read together cover all their servers.
 */
internal fun visibleLibraryIds(userId: KomgaUserId): Query {
    val accounts = AccountsTogether.accountsIn(userId).map { it.value }
    val usersServer = OfflineUserTable.select(OfflineUserTable.serverId).where { OfflineUserTable.id inList accounts }
    return OfflineLibraryTable.select(OfflineLibraryTable.id).where {
        (OfflineLibraryTable.mediaServerId inSubQuery usersServer) or
            (OfflineLibraryTable.mediaServerId eq LocalDevice.SERVER_ID.value)
    }
}
