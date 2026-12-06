// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import snd.komelia.offline.server.ItemOwners
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

/**
 * The libraries of one Komga server out of the app's whole list (several servers, step 4). What acts on "every library"
 * of a server (scan all, empty trash, what a user may see) asks here, so it never reaches another server's.
 */
class ServerLibraries(
    private val allLibraries: StateFlow<List<KomgaLibrary>>,
    private val localIds: StateFlow<Set<KomgaLibraryId>>?,
    private val owners: ItemOwners?,
    private val savedServers: StateFlow<List<OfflineMediaServer>>?,
    private val shownUrl: StateFlow<String>,
) {
    /** The libraries of the server at [url], switched off ones included; never this device's own. */
    suspend fun of(url: String): List<KomgaLibrary> = allLibraries.value.filter { belongs(it, url) }

    suspend fun ofShown(): List<KomgaLibrary> = of(shownUrl.value)

    /** [of] the server shown, following every change. */
    val shown: Flow<List<KomgaLibrary>> = if (savedServers == null) follow(allLibraries, shownUrl)
    else combine(allLibraries, shownUrl, savedServers) { _, url, _ -> of(url) }

    /**
     * The libraries of every server signed in to and of the one shown, by address, following every change; fork
     * (6 Dec): and of a server logged out of that still has downloads.
     */
    val byServer: Flow<Map<String, List<KomgaLibrary>>> =
        combine(allLibraries, shownUrl, savedServers ?: flowOf(emptyList())) { _, shown, saved ->
            val signedIn = (saved.filter { it.signedIn }.map { it.url } + shown).distinct().associateWith { of(it) }
            val signedOut = saved.filterNot { it.signedIn || it.url in signedIn }
                .associate { it.url to of(it.url) }
                .filterValues { it.isNotEmpty() }
            signedIn + signedOut
        }

    private fun follow(libraries: StateFlow<List<KomgaLibrary>>, url: StateFlow<String>) =
        combine(libraries, url) { _, shown -> of(shown) }

    private suspend fun belongs(library: KomgaLibrary, url: String): Boolean {
        if (library.id in localIds?.value.orEmpty()) return false
        val owner = owners?.ofLibrary(library.id)
        // unknown here: the server shown lists it. fork (6 Dec): one logged out of keeps its own (it used to count as
        // the shown one's, so "every library" there reached another server's library ids)
        return if (owner == null) url == shownUrl.value else owner.url == url
    }
}
