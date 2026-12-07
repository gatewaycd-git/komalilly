// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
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

private val logger = KotlinLogging.logger("snd.komelia.offline.server.SavedServers")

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
    /** fork: what logging out of a server forgets of it (everything but its downloads, see KomgaCopyDropAction). */
    private val forget: suspend (OfflineMediaServerId) -> Unit = {},
) {
    private val mutableAll = MutableStateFlow<List<OfflineMediaServer>>(emptyList())

    /** Every Komga server known here (signed in, named, or with downloads), the one used last first. */
    val all: StateFlow<List<OfflineMediaServer>> = mutableAll.asStateFlow()

    private val mutableLoaded = MutableStateFlow(false)

    /** [all] has been read from the database at least once (before that it is empty whatever is saved). */
    val loaded: StateFlow<Boolean> = mutableLoaded.asStateFlow()

    init {
        scope.launch {
            refresh()
            finishForgetting()
        }
    }

    /**
     * fork: a log-out whose forgetting didn't finish (the app was closed meanwhile, or it failed) finishes now; for a
     * server already forgotten this only finds nothing left to forget.
     */
    private suspend fun finishForgetting() {
        all.value.filterNot { it.signedIn }.forEach { server ->
            runCatching { forget(server.id) }.onFailure { e ->
                if (e is CancellationException) throw e
                logger.warn(e) { "Forgetting a logged-out server's list failed; tried again at the next start" }
            }
        }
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

    /**
     * Logged out of [url]: its sign-in is no longer kept, and the device forgets everything of it but its downloads
     * (its name, colour and downloads stay). Marked signed out first, which ends its connection and Komga copy sync.
     */
    suspend fun signedOut(url: String) {
        val server = servers.findByUrl(url) ?: return
        servers.setSignIn(server.id, server.username, signedIn = false, lastUsedDate = server.lastUsedDate)
        refresh()
        // a failure leaves the rest for the next start (finishForgetting); the log-out itself stands
        runCatching { forget(server.id) }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Forgetting a logged-out server's list failed; tried again at the next start" }
        }
    }

    /** Whether a sign-in is kept for the server at [url]. */
    suspend fun isSignedIn(url: String): Boolean = servers.findByUrl(url)?.signedIn == true

    /**
     * fork: for work that writes a server's list while it runs (a download): [wasSignedIn] when it began, and now
     * signed out, so the log-out's forgetting may have run before its writes: it runs again.
     */
    suspend fun forgetIfSignedOutSince(url: String, wasSignedIn: Boolean) {
        if (!wasSignedIn) return
        val server = servers.findByUrl(url) ?: return
        if (!server.signedIn) forget(server.id)
    }

    /** Names a server and sets its colour (a blank name: its address is shown; null colour: none chosen). */
    suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?) {
        servers.setLook(id, name?.trim()?.ifBlank { null }, colour)
        refresh()
    }
}
