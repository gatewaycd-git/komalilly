// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

private val logger = KotlinLogging.logger("snd.komelia.offline.server.ServerConnections")

/** A [ServerConnection] for every server signed in to, and for the one shown (signed in or not). */
class ServerConnections(
    private val savedServers: StateFlow<List<OfflineMediaServer>>,
    private val owners: ItemOwners,
    private val shownUrl: StateFlow<String>,
    private val create: (url: String) -> ServerConnection,
    private val scope: CoroutineScope,
    /**
     * fork: the server at this address was signed out of and its work has ended. What that work was still writing when
     * the sign-out forgot the server's list is forgotten here. See SavedServers.forgetIfSignedOutSince.
     */
    private val workEnded: suspend (url: String) -> Unit = {},
) {
    private val connections = MutableStateFlow<Map<String, ServerConnection>>(emptyMap())

    /** By server address. */
    val all: StateFlow<Map<String, ServerConnection>> = connections.asStateFlow()

    private val following: Job = follow()

    private fun follow(): Job =
        scope.launch {
            combine(savedServers, shownUrl) { saved, shown ->
                saved.filter { it.signedIn }.map { it.url }.toSet() + shown
            }
                .distinctUntilChanged()
                .collect { wanted ->
                    wanted.forEach { connection(it) }
                    val ended = connections.value.filterKeys { it !in wanted }
                    connections.update { it - ended.keys }
                    ended.values.forEach { end(it) }
                }
        }

    private fun end(connection: ServerConnection) {
        connection.close()
        scope.launch {
            connection.awaitEnd()
            try {
                workEnded(connection.url)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                logger.warn(e) { "Failed to forget a signed-out server's list; tried again at the next start" }
            }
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

    /** fork (6 Dec): the servers logged out of besides the one shown; their downloads are still read from here. */
    val signedOutOthers: List<OfflineMediaServer>
        get() = savedServers.value.filter { !it.signedIn && it.url != shownUrl.value }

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
        // logged out of: it can't be had from there (only its downloads are left, which are read from the device)
        val connection = ofOrNull(owners.ofBook(id)) ?: return true
        if (connection.isShown) return null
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

    /** fork (10 Dec): the servers that aren't shown and answer slowly, by address (see [ServerConnection.slow]). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val slowServers: Flow<Set<String>> = connections.flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptySet())
        else combine(all.values.map { connection -> connection.slow.map { connection.url to it } }) { pairs ->
            pairs.filter { it.second }.map { it.first }.toSet()
        }
    }.distinctUntilChanged()

    /** fork (11 Dec): the servers not shown that missed an answer, unconfirmed (see [ServerConnection.unsure]). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val unsureServers: Flow<Set<String>> = connections.flatMapLatest { all ->
        if (all.isEmpty()) flowOf(emptySet())
        else combine(all.values.map { connection -> connection.unsure.map { connection.url to it } }) { pairs ->
            pairs.filter { it.second }.map { it.first }.toSet()
        }
    }.distinctUntilChanged()

    /** The connection that takes care of a book: its server's, when signed in there; otherwise the one shown. */
    /** See [ServerConnection.answersNow]; null when the book is on the server shown, which the app watches itself. */
    suspend fun otherAnswersNow(id: KomgaBookId): Boolean? {
        val connection = ofOrNull(owners.ofBook(id)) ?: return false
        return connection.takeUnless { it.isShown }?.answersNow()
    }

    /** Throw [SignedOutServerException] for an item of a server logged out of (see [ofSeriesOrNull]). */
    suspend fun ofBook(id: KomgaBookId): ServerConnection = of(owners.ofBook(id))
    suspend fun ofSeries(id: KomgaSeriesId): ServerConnection = of(owners.ofSeries(id))
    suspend fun ofLibrary(id: KomgaLibraryId): ServerConnection = of(owners.ofLibrary(id))

    /** Null for a series of a server logged out of. */
    suspend fun ofSeriesOrNull(id: KomgaSeriesId): ServerConnection? = ofOrNull(owners.ofSeries(id))

    private fun of(owner: OfflineMediaServer?): ServerConnection =
        ofOrNull(owner) ?: throw SignedOutServerException(owner?.name ?: owner?.url.orEmpty())

    /**
     * The connection of the item's server; the one shown for an item whose server isn't known. fork (6 Dec): null for
     * a server logged out of, which used to get the one shown: its items were then asked of the wrong server.
     */
    private fun ofOrNull(owner: OfflineMediaServer?): ServerConnection? = when {
        owner == null -> shown()
        owner.url == shownUrl.value -> shown()
        // fork (10 Dec): [owner] may have been read just before a sign-out; whether it is signed in NOW decides
        owner.signedIn -> wantedConnection(owner.url)
        else -> null
    }

    /** Whether the server at [url] is to be connected to now: the one shown, or one signed in to. */
    private fun isWanted(url: String): Boolean =
        url == shownUrl.value || savedServers.value.any { it.url == url && it.signedIn }

    /**
     * fork (10 Dec, CI run 232): the connection of a server signed in to, or null when it no longer is. A download
     * that had read its server as signed in just before the sign-out used to start a new connection here, which
     * nothing closed (that is only done when the server list changes): the signed-out server was then asked, and its
     * library copied, until the app was closed. Checked again once added, for a sign-out at that very moment.
     */
    private fun wantedConnection(url: String): ServerConnection? {
        if (!isWanted(url)) return null
        val kept = connection(url)
        if (isWanted(url)) return kept
        connections.update { if (it[url] === kept) it - url else it }
        end(kept)
        return null
    }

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

/** fork: something needs the server of an item that was logged out of; its words are shown as they are. */
class SignedOutServerException(server: String) : Exception("Sign in to $server again to do this.")
