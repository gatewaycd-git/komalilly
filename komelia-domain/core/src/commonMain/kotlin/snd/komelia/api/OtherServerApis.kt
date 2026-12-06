// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import snd.komelia.komga.api.KomgaApi
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnections
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

/**
 * [OtherServers] over the app's connections: a server that answers is asked itself ([online]); while one doesn't, its
 * items are read from the device as the account there ([fromDevice]), so a downloaded book still opens and what is read
 * is kept for it. fork (6 Dec): a server logged out of has no connection; its downloads are read from the device
 * ([downloadsOf]), and nothing of it is asked of any server.
 */
class OtherServerApis(
    private val connections: ServerConnections,
    private val owners: ItemOwners,
    private val isOffline: StateFlow<Boolean>,
    private val online: (ServerConnection) -> KomgaApi,
    private val fromDevice: suspend (serverUrl: String) -> KomgaApi?,
    /** Whether the Komga libraries are copied to this device; without that, only the server shown can be listed. */
    private val copiesKept: suspend () -> Boolean = { true },
    private val listOwners: ListOwners = ListOwners(),
    private val downloadsOf: suspend (serverUrl: String) -> KomgaApi? = { null },
) : OtherServers {
    private val apis = MutableStateFlow<Map<ServerConnection, KomgaApi>>(emptyMap())

    // offline mode reads everything from the downloads already
    override val active: Boolean
        get() = !isOffline.value && (connections.hasOthers || connections.signedOutOthers.isNotEmpty())

    override suspend fun ofLibrary(id: KomgaLibraryId) = of(owners.ofLibrary(id))
    override suspend fun ofSeries(id: KomgaSeriesId) = of(owners.ofSeries(id))
    override suspend fun ofBook(id: KomgaBookId) = of(owners.ofBook(id))

    override suspend fun libraries(): List<KomgaLibrary> {
        if (!active) return emptyList()
        val signedIn = if (!copiesKept()) emptyList() else connections.all.value.values
            .filterNot { it.isShown }
            .flatMap { fromDevice(it.url)?.libraryApi?.getLibraries().orEmpty() }
        // logged out of: the libraries its downloads are in, whether the copies are kept or not
        val signedOut = connections.signedOutOthers
            .flatMap { downloadsOf(it.url)?.libraryApi?.getLibraries().orEmpty() }
        return signedIn + signedOut
    }

    override val lists: ListOwners? get() = listOwners
    override val shownUrl: String get() = connections.shown().url
    override suspend fun urlOfLibrary(id: KomgaLibraryId) = otherUrl(owners.ofLibrary(id))
    override suspend fun urlOfSeries(id: KomgaSeriesId) = otherUrl(owners.ofSeries(id))
    override suspend fun urlOfBook(id: KomgaBookId) = otherUrl(owners.ofBook(id))

    private fun otherUrl(owner: OfflineMediaServer?): String? = when {
        owner == null || owner.url == connections.shown().url -> null
        owner.signedIn -> owner.url.takeIf { connections.all.value[it]?.isShown == false }
        else -> owner.url
    }

    override suspend fun answering(): Map<String, KomgaApi> = connections.all.value.values
        .filter { !it.isShown && it.user.value != null }
        .associate { it.url to onlineApi(it) }

    /** The server at [url] itself, whether it answers or not; null for the one shown, unless [shownToo]. */
    fun onlineApiOf(url: String, shownToo: Boolean = false): KomgaApi? =
        connections.all.value[url]?.takeIf { shownToo || !it.isShown }?.let { onlineApi(it) }

    override suspend fun byUrl(url: String): KomgaApi? {
        if (connections.signedOutOthers.any { it.url == url }) return downloadsOf(url)
        val connection = connections.all.value[url]?.takeUnless { it.isShown } ?: return null
        if (connection.user.value == null) fromDevice(url)?.let { return it }
        return onlineApi(connection)
    }

    private suspend fun of(owner: OfflineMediaServer?): KomgaApi? {
        if (owner != null && !owner.signedIn) return otherUrl(owner)?.let { downloadsOf(it) }
        val connection = owner?.let { connections.all.value[it.url] }
        if (connection == null || connection.isShown) return null
        if (connection.user.value == null) fromDevice(connection.url)?.let { return it }
        return onlineApi(connection)
    }

    private fun onlineApi(connection: ServerConnection): KomgaApi {
        apis.value[connection]?.let { return it }
        val created = online(connection)
        val current = connections.all.value.values
        apis.update { known ->
            // logged out of since: forgotten with its connection
            val kept = known.filterKeys { it in current }
            if (connection in kept) kept else kept + (connection to created)
        }
        return apis.value[connection] ?: created
    }
}
