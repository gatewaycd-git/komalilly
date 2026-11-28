// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

/** Which server a library, series or book belongs to, as far as this device knows (the Komga copy, the downloads). */
interface ItemOwnerRepository {
    suspend fun serverOfLibrary(id: KomgaLibraryId): OfflineMediaServerId?
    suspend fun serverOfSeries(id: KomgaSeriesId): OfflineMediaServerId?
    suspend fun serverOfBook(id: KomgaBookId): OfflineMediaServerId?
}

/** [ItemOwnerRepository] with the answers remembered: asked for every cover and page while several servers are used. */
class ItemOwners(
    private val repository: ItemOwnerRepository,
    private val servers: StateFlow<List<OfflineMediaServer>>,
    /** For a server not among [servers] yet: they're still being read right after the app started. */
    private val findServer: suspend (OfflineMediaServerId) -> OfflineMediaServer?,
) {
    private val known = LinkedHashMap<String, OfflineMediaServerId>()
    private var knownFor: List<OfflineMediaServerId> = emptyList()
    private val mutex = Mutex()

    suspend fun ofLibrary(id: KomgaLibraryId): OfflineMediaServer? =
        find("library:${id.value}") { repository.serverOfLibrary(id) }

    suspend fun ofSeries(id: KomgaSeriesId): OfflineMediaServer? =
        find("series:${id.value}") { repository.serverOfSeries(id) }

    suspend fun ofBook(id: KomgaBookId): OfflineMediaServer? =
        find("book:${id.value}") { repository.serverOfBook(id) }

    private suspend fun find(key: String, look: suspend () -> OfflineMediaServerId?): OfflineMediaServer? {
        val all = servers.value
        val remembered = mutex.withLock {
            // a server added or gone (or the same one at a new address): items can have moved with it
            val ids = all.map { it.id }
            if (ids != knownFor) {
                known.clear()
                knownFor = ids
            }
            known[key]
        }
        val id = remembered ?: look()?.also { found -> remember(key, found) } ?: return null
        return all.firstOrNull { it.id == id } ?: findServer(id)
    }

    private suspend fun remember(key: String, id: OfflineMediaServerId) = mutex.withLock {
        known[key] = id
        if (known.size > REMEMBERED_AT_MOST) known.remove(known.keys.first())
    }

    private companion object {
        const val REMEMBERED_AT_MOST = 5000
    }
}
