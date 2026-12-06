// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.flow.StateFlow
import snd.komelia.komga.api.KomgaApi
import snd.komelia.offline.OfflineDependencies
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.OfflineTogether
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

/**
 * [OtherServers] while everything is read from the downloads (offline mode, or no server answers): the other servers
 * (signed in to or not) are read from the device too, each as the account there ([fromDevice]), so what is read of
 * their books is kept for that account and sent to that server later. Nothing is ever asked over the network.
 */
class OfflineOtherServers(
    private val savedServers: StateFlow<List<OfflineMediaServer>>,
    private val owners: ItemOwners,
    private val together: OfflineTogether,
    private val fromDevice: suspend (serverUrl: String) -> KomgaApi?,
) : OtherServers {
    // not read yet, right after the app started: there may be others. fork (6 Dec): logged out of or not, every
    // server's downloads are read
    override val active: Boolean
        get() = savedServers.value.let { known -> known.isEmpty() || known.size > 1 }

    override suspend fun ofLibrary(id: KomgaLibraryId) = of(owners.ofLibrary(id))
    override suspend fun ofSeries(id: KomgaSeriesId) = of(owners.ofSeries(id))
    override suspend fun ofBook(id: KomgaBookId) = of(owners.ofBook(id))

    override suspend fun libraries(): List<KomgaLibrary> =
        if (!active) emptyList()
        else together.others().flatMap { fromDevice(it.url)?.libraryApi?.getLibraries().orEmpty() }

    override suspend fun urlOfLibrary(id: KomgaLibraryId) = otherUrl(owners.ofLibrary(id))
    override suspend fun urlOfSeries(id: KomgaSeriesId) = otherUrl(owners.ofSeries(id))
    override suspend fun urlOfBook(id: KomgaBookId) = otherUrl(owners.ofBook(id))
    override suspend fun byUrl(url: String): KomgaApi? = fromDevice(url)

    private suspend fun of(owner: OfflineMediaServer?): KomgaApi? = otherUrl(owner)?.let { fromDevice(it) }

    private suspend fun otherUrl(owner: OfflineMediaServer?): String? {
        if (owner == null) return null
        return together.others().firstOrNull { it.id == owner.id }?.url
    }

    companion object {
        fun of(offline: OfflineDependencies): OfflineOtherServers? {
            val servers = offline.savedServers ?: return null
            val owners = offline.itemOwners ?: return null
            val together = offline.offlineTogether ?: return null
            return OfflineOtherServers(servers.all, owners, together, offline.downloadsApiOf)
        }
    }
}

/** [lookup] for offline: lists across libraries are always read from the device, every server's together. */
class OfflineTogetherLookup(
    private val lookup: LocalLibraryLookup,
    private val together: OfflineTogether,
) : LocalLibraryLookup {
    // written out: with "by lookup" the web build's compiler fails
    override suspend fun localLibraryIds() = lookup.localLibraryIds()
    override suspend fun libraryOfSeries(seriesId: KomgaSeriesId) = lookup.libraryOfSeries(seriesId)
    override suspend fun libraryOfBook(bookId: KomgaBookId) = lookup.libraryOfBook(bookId)
    override suspend fun allLibrariesFromDevice(): Boolean {
        together.refresh()
        return true
    }
}
