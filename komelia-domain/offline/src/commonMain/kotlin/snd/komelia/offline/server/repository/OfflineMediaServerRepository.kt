// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server.repository

import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

interface OfflineMediaServerRepository {
    /** Saves the server's id and address only; its name, colour and sign-in are set by the functions below. */
    suspend fun save(server: OfflineMediaServer)

    /** Sets the name and colour (null: none chosen). */
    suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?)

    /** Records the kept sign-in: the account, whether one is kept, and when it was last used. */
    suspend fun setSignIn(id: OfflineMediaServerId, username: String?, signedIn: Boolean, lastUsedDate: Instant?)

    suspend fun setDataSyncDate(id: OfflineMediaServerId, date: Instant)
    suspend fun setReadProgressSyncDate(id: OfflineMediaServerId, date: Instant)

    suspend fun setPlainHttpAllowed(id: OfflineMediaServerId, allowed: Boolean)

    suspend fun get(id: OfflineMediaServerId): OfflineMediaServer
    suspend fun find(id: OfflineMediaServerId): OfflineMediaServer?
    suspend fun findAll(): List<OfflineMediaServer>
    suspend fun findByUrl(url: String): OfflineMediaServer?
    suspend fun findByUserId(userId: KomgaUserId): OfflineMediaServer?

    suspend fun delete(id: OfflineMediaServerId)
}