// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.Job
import snd.komga.client.sse.KomgaEvent
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.book.KomgaBookId
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
    private val savedServers: StateFlow<List<OfflineMediaServer>>,
    private val owners: ItemOwners,
    private val shownUrl: StateFlow<String>,
    private val create: (url: String) -> ServerConnection,
    scope: CoroutineScope,
) {
    private val connections = MutableStateFlow<Map<String, ServerConnection>>(emptyMap())

    /** By server address. */
    val all: StateFlow<Map<String, ServerConnection>> = connections.asStateFlow()

    private val following: Job = follow(scope)

    private fun follow(scope: CoroutineScope): Job =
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

    /** Ends every connection (the app, or a test, is over). */
    fun close() {
        following.cancel()
        connections.value.values.forEach { it.close() }
    }

    /** The connection of the server shown. */
    fun shown(): ServerConnection = connection(shownUrl.value)

    /** Whether there is a server signed in to besides the one shown (else nothing needs looking up). */
    val hasOthers: Boolean get() = savedServers.value.any { it.signedIn && it.url != shownUrl.value }

    /** Live events of the servers that aren't shown. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val backgroundEvents: Flow<KomgaEvent> =
        connections.flatMapLatest { all -> all.values.map { it.backgroundEvents }.merge() }

    /** Who is signed in on each server that answers now, by its address. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val users: Flow<Map<String, KomgaUserId?>> = connections.flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptyMap())
        else combine(all.values.map { connection -> connection.user.map { connection.url to it?.id } }) { it.toMap() }
    }.distinctUntilChanged()

    /** The account on each server that answers now, by its address. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val accounts: Flow<Map<String, KomgaUser>> = connections.flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptyMap())
        else combine(all.values.map { connection -> connection.user.map { connection.url to it } }) { pairs ->
            pairs.mapNotNull { (url, user) -> user?.let { url to it } }.toMap()
        }
    }.distinctUntilChanged()

    /** Whether a server other than the one shown answers: the app then goes on while the shown one doesn't. */
    val othersAnswer: Flow<Boolean> = combine(users, shownUrl) { users, shown ->
        users.any { (url, user) -> url != shown && user != null }
    }.distinctUntilChanged()

    /**
     * Whether a book can't be had from its server now: that isn't the one shown, and it doesn't answer. Null when it's
     * the one shown (or nothing is known about the book).
     */
    suspend fun isOtherServerDown(id: KomgaBookId): Boolean? {
        val connection = ofBook(id).takeUnless { it.isShown } ?: return null
        return connection.user.value == null
    }

    /** How the servers that aren't shown are doing, by address, where there is something to say. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val troubles: Flow<Map<String, ServerConnection.Trouble>> = connections.flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptyMap())
        else combine(all.values.map { connection -> connection.trouble.map { connection.url to it } }) { pairs ->
            pairs.mapNotNull { (url, trouble) -> trouble?.let { url to it } }.toMap()
        }
    }.distinctUntilChanged()

    /** The connection that takes care of a book: its server's, when signed in there; otherwise the one shown. */
    /** See [ServerConnection.answersNow]; null when the book is on the server shown, which the app watches itself. */
    suspend fun otherAnswersNow(id: KomgaBookId): Boolean? = ofBook(id).takeUnless { it.isShown }?.answersNow()

    suspend fun ofBook(id: KomgaBookId): ServerConnection = of(owners.ofBook(id))
    suspend fun ofSeries(id: KomgaSeriesId): ServerConnection = of(owners.ofSeries(id))
    suspend fun ofLibrary(id: KomgaLibraryId): ServerConnection = of(owners.ofLibrary(id))

    private fun of(owner: OfflineMediaServer?): ServerConnection =
        if (owner == null || !owner.signedIn) shown() else connection(owner.url)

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
