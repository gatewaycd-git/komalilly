// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_unavailable_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_series_message_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_book_message_offline
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.ui.common.isLocalLibrary
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import cafe.adriel.voyager.navigator.Navigator
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_book_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_go_offline_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_series_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.offline.server.ServerConnections
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId

private val logger = KotlinLogging.logger("snd.komelia.ui.heartbeat.ServerAvailability")

enum class UnavailableItem { BOOK, SERIES }

/**
 * Keeps the user out of pages that can't load: while online but the server isn't answering, opening a book
 * that isn't downloaded, or a series with nothing downloaded, shows [ServerAvailabilityDialog] instead of
 * navigating to a page that would only show a connection error.
 */
class ServerAvailability(
    private val heartbeat: ServerHeartbeat?,
    private val isOffline: StateFlow<Boolean>,
    private val bookRepository: OfflineBookRepository?,
    private val scope: CoroutineScope,
    /**
     * The server has been down past the timeout and the app already shows the device's copy and downloads: books and
     * series that aren't downloaded still can't be opened (user, 2026-11-19), but the message no longer offers
     * "Go offline".
     */
    val showingDownloads: StateFlow<Boolean> = MutableStateFlow(false),
    /** fork (several servers, step 6): the other servers signed in to */
    private val connections: ServerConnections? = null,
) {
    /**
     * Online and the server isn't answering: from the first failed check (the amber "retrying" bar) on, not only
     * after the timeout. Books and series that need the server grey out and can't be opened, so nothing leads into
     * a page or reader that can only fail (user, 2026-11-10). Clears as soon as the server answers again.
     * Offline mode has its own handling.
     */
    val unreachable: StateFlow<Boolean> = (heartbeat?.state ?: MutableStateFlow(HeartbeatState()))
        .combine(isOffline) { state, offline ->
            !offline && (state.serverDown || state.reconnecting || state.signInNeeded)
        }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * Online and the server isn't answering (retrying or down): pages that fail to load show a calm
     * "Waiting for the server" placeholder instead of an error, and reload by themselves when it answers.
     */
    val waiting: StateFlow<Boolean> = (heartbeat?.state ?: MutableStateFlow(HeartbeatState()))
        .combine(isOffline) { state, offline -> !offline && (state.serverDown || state.reconnecting) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * The book open in a reader, if any. While it's a downloaded book the "Can't reach the server" dialog
     * waits until the reader is closed: reading doesn't need the server.
     */
    val readingBookId = MutableStateFlow<KomgaBookId?>(null)

    /** Offline mode (the dialog's wording differs: go online rather than wait for the server). */
    val offline: StateFlow<Boolean> get() = isOffline

    var blocked by mutableStateOf<UnavailableItem?>(null)
        private set

    /** [unreachable]: its server is down (or offline mode): only what's on this device opens (user, 2026-11-19). */
    fun openBook(book: KomeliaBook, unreachable: Boolean, open: () -> Unit) {
        if ((unreachable || isOffline.value) && !book.downloaded) blocked = UnavailableItem.BOOK
        else open()
    }

    /**
     * As [openBook]; what is downloaded is looked up first. fork (22 Dec): only when it matters, and not in the card's
     * own scope: a card replaced as its list refreshed took the tap with it, and nothing opened.
     */
    fun openSeries(seriesId: KomgaSeriesId, unreachable: Boolean, open: () -> Unit) {
        if (!unreachable && !isOffline.value) open()
        else scope.launch {
            val downloaded = hasDownloads(seriesId)
            withContext(Dispatchers.Main) { if (downloaded) open() else blocked = UnavailableItem.SERIES }
        }
    }

    /** Asks the servers whether the sign-ins still work: whether the one shown accepts it. */
    suspend fun signInWorks(): Boolean {
        connections?.wake()
        val check = heartbeat ?: return false
        return check.checkNow() && !check.state.value.signInNeeded
    }

    fun dismiss() {
        blocked = null
    }

    private suspend fun hasDownloads(seriesId: KomgaSeriesId): Boolean {
        val repository = bookRepository ?: return false
        return try {
            repository.findAllNotDeleted(seriesId).any { it.fileDownloaded }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Failed to look up downloads of series $seriesId" }
            false
        }
    }
}

val LocalServerAvailability = staticCompositionLocalOf<ServerAvailability?> { null }

/**
 * Whether the server [libraryId]'s library is on can't be reached now (several servers, step 5): one server's trouble
 * greys out its own items only. Online only; offline mode is for everything.
 */
@Composable
fun isServerUnreachable(libraryId: KomgaLibraryId): Boolean {
    val kinds = LocalLibraryKinds.current
    val other = kinds.otherServers[libraryId]
    val shownUnreachable = LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false
    if (other == null) return shownUnreachable && libraryId !in kinds.localIds
    return when (kinds.troubles[other.url]) {
        Trouble.NOT_ANSWERING, Trouble.SIGN_IN_AGAIN -> true
        Trouble.GETTING_ITS_LIST, null -> false
    }
}

/**
 * Wraps a book card's click so it can't open a page that needs the unreachable server: a Komga book that isn't
 * downloaded (user, 2026-11-19). Books in a local library are on this device and always open.
 */
@Composable
fun guardBookClick(book: KomeliaBook, onClick: (() -> Unit)?): (() -> Unit)? {
    val availability = LocalServerAvailability.current ?: return onClick
    if (onClick == null || isLocalLibrary(book.libraryId)) return onClick
    val unreachable = isServerUnreachable(book.libraryId)
    return { availability.openBook(book, unreachable, onClick) }
}

/**
 * Wraps a series card's click so it can't open a Komga series with nothing downloaded while the server is down.
 * Series in a local library are on this device and always open.
 */
@Composable
fun guardSeriesClick(seriesId: KomgaSeriesId, libraryId: KomgaLibraryId, onClick: (() -> Unit)?): (() -> Unit)? {
    val availability = LocalServerAvailability.current ?: return onClick
    if (onClick == null || isLocalLibrary(libraryId)) return onClick
    val unreachable = isServerUnreachable(libraryId)
    return { availability.openSeries(seriesId, unreachable, onClick) }
}

/** App-wide; placed next to [ServerHeartbeatDialogs] in the root navigator's content. */
@Composable
fun ServerAvailabilityDialog(
    availability: ServerAvailability,
    heartbeatState: ServerHeartbeatState?,
    navigator: Navigator,
) {
    val item = availability.blocked ?: return
    val coroutineScope = rememberCoroutineScope()
    var canGoOffline by remember { mutableStateOf(false) }
    // already showing downloads: there's nothing to switch to, so no "Go offline"
    val showingDownloads = availability.showingDownloads.collectAsState().value
    val offline = availability.offline.collectAsState().value
    // fork (several servers, step 5): another server's book, or others answer: going offline would cut those off too
    val shownUnreachable = availability.unreachable.collectAsState().value
    val othersAnswer = heartbeatState?.othersAnswer?.collectAsState(false)?.value ?: false
    val offersOffline = !showingDownloads && !offline && shownUnreachable && !othersAnswer
    LaunchedEffect(offersOffline) {
        canGoOffline = offersOffline && heartbeatState?.findOfflineUser() != null
    }

    val message = stringResource(
        when (item) {
            UnavailableItem.BOOK ->
                if (offline) Res.string.unavailable_book_message_offline else Res.string.unavailable_book_message
            UnavailableItem.SERIES ->
                if (offline) Res.string.unavailable_series_message_offline else Res.string.unavailable_series_message
        }
    )
    val hint = stringResource(Res.string.unavailable_go_offline_hint)
    AlertDialog(
        onDismissRequest = availability::dismiss,
        title = {
            Text(stringResource(if (offline) Res.string.book_unavailable_offline else Res.string.unavailable_title))
        },
        text = { Text(if (canGoOffline) "$message $hint" else message) },
        confirmButton = {
            TextButton(onClick = availability::dismiss) { Text(stringResource(Res.string.heartbeat_ok)) }
        },
        dismissButton = {
            if (canGoOffline && heartbeatState != null) {
                TextButton(onClick = {
                    availability.dismiss()
                    coroutineScope.launch { heartbeatState.goOffline(navigator) }
                }) { Text(stringResource(Res.string.heartbeat_go_offline)) }
            }
        },
    )
}
