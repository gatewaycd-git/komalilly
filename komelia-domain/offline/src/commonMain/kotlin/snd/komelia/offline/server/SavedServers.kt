// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import kotlin.time.Clock

/**
 * The Komga servers this device knows (several servers, step 1): their names and colours, and which ones a sign-in
 * is kept for, so switching to one needs no password. The sign-in itself (cookie or API key) is in the
 * [snd.komelia.settings.SecretsRepository], under the server's address.
 */
class SavedServers(
    private val servers: OfflineMediaServerRepository,
    private val saveServer: MediaServerSaveAction,
    scope: CoroutineScope,
    private val clock: Clock = Clock.System,
) {
    private val mutableAll = MutableStateFlow<List<OfflineMediaServer>>(emptyList())

    /** Every Komga server known here (signed in, named, or with downloads), the one used last first. */
    val all: StateFlow<List<OfflineMediaServer>> = mutableAll.asStateFlow()

    private val mutableLoaded = MutableStateFlow(false)

    /** [all] has been read from the database at least once (before that it is empty whatever is saved). */
    val loaded: StateFlow<Boolean> = mutableLoaded.asStateFlow()

    init {
        scope.launch { refresh() }
    }

    suspend fun refresh() {
        mutableAll.value = servers.findAll()
            .filterNot { LocalDevice.isLocal(it.id) }
            .sortedByDescending { it.lastUsedDate }
        mutableLoaded.value = true
    }

    suspend fun findByUrl(url: String): OfflineMediaServer? = servers.findByUrl(url)

    /**
     * A sign-in to [url] worked (typed in, or the kept one at start-up): it's kept, and this is the server used last.
     */
    suspend fun signedIn(url: String, username: String?): OfflineMediaServer {
        val server = saveServer.execute(url)
        servers.setSignIn(server.id, username ?: server.username, signedIn = true, lastUsedDate = clock.now())
        refresh()
        return servers.find(server.id) ?: server
    }

    /** Whether plain http:// may be used for the server at [url]; nothing to do for one not known here yet. */
    suspend fun setPlainHttpAllowed(url: String, allowed: Boolean) {
        val server = servers.findByUrl(url) ?: return
        servers.setPlainHttpAllowed(server.id, allowed)
        refresh()
    }

    /** Logged out of [url]: its sign-in is no longer kept (its name, colour and downloads stay). */
    suspend fun signedOut(url: String) {
        val server = servers.findByUrl(url) ?: return
        servers.setSignIn(server.id, server.username, signedIn = false, lastUsedDate = server.lastUsedDate)
        refresh()
    }

    /** Names a server and sets its colour (a blank name: its address is shown; null colour: none chosen). */
    suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?) {
        servers.setLook(id, name?.trim()?.ifBlank { null }, colour)
        refresh()
    }
}
