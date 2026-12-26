// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_library_scan
import kotlinx.coroutines.flow.update
import snd.komga.client.book.KomgaMediaStatus
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.offline.server.ServerConnection
import snd.komelia.offline.server.ServerConnections
import snd.komga.client.user.KomgaUser
import snd.komelia.ServerLibraries
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.ServerRemoval
import snd.komelia.ui.error.plainErrorText
import org.jetbrains.compose.resources.getString
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_removed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_removed_kept
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.accounts.AccountsLibrariesViewModel")

/**
 * Settings › Accounts & libraries, the Komga card: the server's libraries with their counts and a switch each
 * (switched off = hidden in this app only, see [snd.komelia.api.HiddenLibrariesKomgaApi]), Komga's library actions
 * and "Scan library files" for all of them.
 */
class AccountsLibrariesViewModel(
    private val serverLibraries: ServerLibraries,
    private val settingsRepository: CommonSettingsRepository,
    private val libraryApi: KomgaLibraryApi,
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    private val notifications: AppNotifications,
    private val taskEmitter: OfflineTaskEmitter?,
    private val connections: ServerConnections? = null,
    private val heartbeat: ServerHeartbeat? = null,
    private val bookApiOf: (serverUrl: String) -> KomgaBookApi = { bookApi },
    private val removal: ServerRemoval? = null,
) : ScreenModel {
    /** The Komga (or downloaded) libraries, switched off ones included; local libraries have their own cards. */
    val librariesByServer: StateFlow<Map<String, List<KomgaLibrary>>> =
        serverLibraries.byServer.stateIn(screenModelScope, Eagerly, emptyMap())

    /** fork (several servers, step 6): who is signed in on each server that answers, and what else there is to say. */
    val accounts: StateFlow<Map<String, KomgaUser>> =
        (connections?.accounts ?: flowOf(emptyMap())).stateIn(screenModelScope, Eagerly, emptyMap())
    val troubles: StateFlow<Map<String, ServerConnection.Trouble>> =
        (connections?.troubles ?: flowOf(emptyMap())).stateIn(screenModelScope, Eagerly, emptyMap())

    /** Whether the server shown refuses the sign-in. */
    val shownNeedsSignIn: StateFlow<Boolean> =
        (heartbeat?.state?.map { it.signInNeeded } ?: flowOf(false)).stateIn(screenModelScope, Eagerly, false)

    /** Servers with books that can't be read; looked at when a card's server settings are opened. */
    private val mutableMediaErrors = MutableStateFlow<Set<String>>(emptySet())
    val mediaErrors = mutableMediaErrors.asStateFlow()

    fun checkMedia(serverUrl: String) = screenModelScope.launch {
        // only a mark: without an answer there is none, and the page itself says what's wrong
        runCatching {
            bookApiOf(serverUrl).getBookList(
                allOfBooks {
                    anyOf {
                        mediaStatus { isEqualTo(KomgaMediaStatus.ERROR) }
                        mediaStatus { isEqualTo(KomgaMediaStatus.UNSUPPORTED) }
                    }
                },
                null, KomgaPageRequest(size = 0),
            ).totalElements > 0
        }.onSuccess { found ->
            mutableMediaErrors.update { if (found) it + serverUrl else it - serverUrl }
        }
    }

    /** "Try again" on a card: every server is asked now. */
    fun askAgain() {
        connections?.wake()
        heartbeat?.wake()
        // fork: and the counts again (a failed one stayed blank)
        librariesByServer.value.values.flatten().forEach { loadCounts(it.id) }
    }

    val hidden: StateFlow<Set<KomgaLibraryId>> = settingsRepository.getHiddenLibraries()
        .map { ids -> ids.map { KomgaLibraryId(it) }.toSet() }
        .stateIn(screenModelScope, Eagerly, emptySet())

    /** (series, books) per library; missing while loading or when the count failed. */
    private val mutableCounts = MutableStateFlow<Map<KomgaLibraryId, Pair<Int, Int>>>(emptyMap())
    val counts = mutableCounts.asStateFlow()

    init {
        // fork: every server is asked when the page opens: one that's down is asked less and less often (up to every
        // 5 minutes), so one that came back showed "Not answering" for minutes here
        connections?.wake()
        // (waking the server check also asks often for a while: only when it last didn't answer)
        if (heartbeat?.state?.value?.serverReachable != true) heartbeat?.wake()
        // fork: counted again when a server's state changes (back, down, or needing a sign-in): counts made while it
        // was down are the device's (downloads only) and stayed so once it was back
        combine(
            librariesByServer.map { servers -> servers.values.flatten().map { it.id } }.distinctUntilChanged(),
            troubles,
            heartbeat?.state?.map { it.serverDown }?.distinctUntilChanged() ?: flowOf(false),
        ) { ids, _, _ -> ids }
            .onEach { ids -> ids.forEach { loadCounts(it) } }
            .launchIn(screenModelScope)
    }

    // naming the library keeps these counts whole even while it's switched off
    private fun loadCounts(id: KomgaLibraryId) = screenModelScope.launch {
        // fork: a failed count is tried once more a little later (it stayed blank, with nothing said)
        repeat(COUNT_TRIES) { attempt ->
            try {
                val series = seriesApi.getSeriesList(
                    allOfSeries { library { isEqualTo(id) } }, null, KomgaPageRequest(size = 0)
                ).totalElements
                val books = bookApi.getBookList(
                    allOfBooks { library { isEqualTo(id) } }, null, KomgaPageRequest(size = 0)
                ).totalElements
                mutableCounts.value += id to (series to books)
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.info { "Library ${id.value} couldn't be counted (${e::class.simpleName})" }
                if (attempt < COUNT_TRIES - 1) delay(COUNT_RETRY)
            }
        }
    }

    fun setShown(id: KomgaLibraryId, shown: Boolean) = screenModelScope.launch {
        val ids = hidden.value.let { if (shown) it - id else it + id }
        settingsRepository.putHiddenLibraries(ids.map { it.value }.toSet())
    }

    /** "Scan library files" on the card: every library of the server, like Komga's "Scan all libraries". */
    fun scanAll(serverUrl: String) = notifications.runCatchingToNotifications(screenModelScope) {
        serverLibraries.of(serverUrl).forEach { libraryApi.scan(it.id) }
        notifications.add(AppNotification.Normal(getString(Res.string.notice_library_scan)))
    }

    /** fork (several servers, step 6): plain http:// for one server; off also logs out of it (the caller does). */
    fun setPlainHttp(saved: SavedServers?, server: OfflineMediaServer, allowed: Boolean) =
        notifications.runCatchingToNotifications(screenModelScope) { saved?.setPlainHttpAllowed(server.url, allowed) }

    /** fork (several servers, step 1): names a server and sets its colour. */
    fun setServerLook(saved: SavedServers?, server: OfflineMediaServer, name: String, colour: Long) =
        notifications.runCatchingToNotifications(screenModelScope) { saved?.setLook(server.id, name, colour) }

    fun libraryActions() = LibraryMenuActions(libraryApi, notifications, taskEmitter, screenModelScope)

    /**
     * fork (6 Dec): removing a server logged out of. [hasDownloads] null while it's being looked up; [error] stays in
     * the dialog, beside its buttons; [gone]: the server was removed though something went wrong after (only Close).
     */
    data class Removing(
        val server: OfflineMediaServer,
        val hasDownloads: Boolean? = null,
        val working: Boolean = false,
        val error: String? = null,
        val gone: Boolean = false,
        /** Its downloads are in the app's own storage: kept, they'd still be deleted with the app. */
        val goesWithTheApp: Boolean = false,
    )

    private val mutableRemoving = MutableStateFlow<Removing?>(null)
    val removing: StateFlow<Removing?> = mutableRemoving.asStateFlow()
    val canRemove: Boolean get() = removal != null

    fun askRemove(server: OfflineMediaServer) {
        val removal = removal ?: return
        mutableRemoving.value = Removing(server)
        screenModelScope.launch {
            // can't tell: asked as if it had some, so nothing is deleted without asking
            val has = runCatching { removal.hasDownloads(server.id) }.getOrElse { e ->
                if (e is CancellationException) throw e
                logger.warn(e) { "Couldn't tell whether ${server.url} has downloads" }
                true
            }
            // can't tell: not said (a note, not a question; the books are where they always were)
            val withTheApp = has && runCatching { removal.downloadsGoWithTheApp(server.id) }.getOrElse { e ->
                if (e is CancellationException) throw e
                logger.warn(e) { "Couldn't tell where ${server.url}'s downloads are" }
                false
            }
            mutableRemoving.update {
                it?.takeIf { it.server.id == server.id }?.copy(hasDownloads = has, goesWithTheApp = withTheApp)
            }
        }
    }

    fun remove(keepDownloads: Boolean) {
        val removal = removal ?: return
        val asked = mutableRemoving.value?.takeIf { !it.working && !it.gone } ?: return
        mutableRemoving.value = asked.copy(working = true, error = null)
        screenModelScope.launch {
            val name = asked.server.name ?: asked.server.url
            try {
                val message = if (keepDownloads && asked.hasDownloads != false) {
                    val kept = removal.removeKeepingDownloads(asked.server.id)
                    kept.folder?.let { getString(Res.string.accounts_removed_kept, name, it) }
                        ?: getString(Res.string.accounts_removed, name)
                } else {
                    removal.removeWithDownloads(asked.server.id)
                    getString(Res.string.accounts_removed, name)
                }
                mutableRemoving.value = null
                notifications.add(AppNotification.Success(message))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Removing ${asked.server.url} failed" }
                val gone = runCatching { removal.isGone(asked.server.id) }.getOrDefault(false)
                mutableRemoving.value = asked.copy(working = false, error = plainErrorText(e), gone = gone)
            }
        }
    }

    fun dismissRemove() {
        if (mutableRemoving.value?.working != true) mutableRemoving.value = null
    }
}

private const val COUNT_TRIES = 2
private val COUNT_RETRY = 10.seconds
