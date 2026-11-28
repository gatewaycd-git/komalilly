// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import snd.komelia.offline.server.model.OfflineMediaServer

/** A [ServerConnection] for every server signed in to, and for the one shown (signed in or not). */
class ServerConnections(
    savedServers: StateFlow<List<OfflineMediaServer>>,
    private val shownUrl: StateFlow<String>,
    private val create: (url: String) -> ServerConnection,
    scope: CoroutineScope,
) {
    private val connections = MutableStateFlow<Map<String, ServerConnection>>(emptyMap())

    /** By server address. */
    val all: StateFlow<Map<String, ServerConnection>> = connections.asStateFlow()

    init {
        scope.launch {
            combine(savedServers, shownUrl) { saved, shown ->
                saved.filter { it.signedIn }.map { it.url }.toSet() + shown
            }
                .distinctUntilChanged()
                .collect { wanted ->
                    wanted.forEach { connection(it) }
                    val ended = connections.value.filterKeys { it !in wanted }
                    connections.update { it - ended.keys }
                    ended.values.forEach { it.close() }
                }
        }
    }

    /** The connection of the server shown. */
    fun shown(): ServerConnection = connection(shownUrl.value)

    /** The app is back in front: every server is asked now. */
    fun wake() = connections.value.values.forEach { it.wake() }

    /** "Keep a copy of the Komga library list" was switched on: every server that answers gets its copy. */
    fun makeCopies() = connections.value.values.forEach { connection ->
        connection.user.value?.let { connection.copySync.startIfNeeded(it) }
    }

    private fun connection(url: String): ServerConnection {
        connections.value[url]?.let { return it }
        val created = create(url)
        connections.update { if (url in it) it else it + (url to created) }
        // only the one kept is started, when two asked at the same moment
        return connections.value.getValue(url).also { it.start() }
    }
}
