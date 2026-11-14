// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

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
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId

private val logger = KotlinLogging.logger { }

enum class UnavailableItem { BOOK, SERIES }

/**
 * Keeps the user out of pages that can't load: while online but the server isn't answering, opening a book
 * that isn't downloaded, or a series with nothing downloaded, shows [ServerAvailabilityDialog] instead of
 * navigating to a page that would only show a connection error.
 */
class ServerAvailability(
    heartbeat: ServerHeartbeat?,
    isOffline: StateFlow<Boolean>,
    private val bookRepository: OfflineBookRepository?,
    scope: CoroutineScope,
) {
    /**
     * Online and the server isn't answering: from the first failed check (the amber "retrying" bar) on, not only
     * after the timeout. Books and series that need the server grey out and can't be opened, so nothing leads into
     * a page or reader that can only fail (user, 2026-11-10). Clears as soon as the server answers again.
     * Offline mode has its own handling.
     */
    val unreachable: StateFlow<Boolean> = (heartbeat?.state ?: MutableStateFlow(HeartbeatState()))
        .combine(isOffline) { state, offline -> !offline && (state.serverDown || state.reconnecting) }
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

    var blocked by mutableStateOf<UnavailableItem?>(null)
        private set

    fun openBook(book: KomeliaBook, open: () -> Unit) {
        if (unreachable.value && !book.downloaded) blocked = UnavailableItem.BOOK
        else open()
    }

    suspend fun openSeries(seriesId: KomgaSeriesId, open: () -> Unit) {
        if (unreachable.value && !hasDownloads(seriesId)) blocked = UnavailableItem.SERIES
        else open()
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

/** Wraps a book card's click so it can't open a page that needs the unreachable server. */
@Composable
fun guardBookClick(book: KomeliaBook, onClick: (() -> Unit)?): (() -> Unit)? {
    val availability = LocalServerAvailability.current ?: return onClick
    if (onClick == null) return null
    return { availability.openBook(book, onClick) }
}

/** Wraps a series card's click so it can't open a series with nothing downloaded while the server is down. */
@Composable
fun guardSeriesClick(seriesId: KomgaSeriesId, onClick: (() -> Unit)?): (() -> Unit)? {
    val availability = LocalServerAvailability.current ?: return onClick
    if (onClick == null) return null
    val coroutineScope = rememberCoroutineScope()
    return { coroutineScope.launch { availability.openSeries(seriesId, onClick) } }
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
    LaunchedEffect(Unit) { canGoOffline = heartbeatState?.findOfflineUser() != null }

    val message = stringResource(
        when (item) {
            UnavailableItem.BOOK -> Res.string.unavailable_book_message
            UnavailableItem.SERIES -> Res.string.unavailable_series_message
        }
    )
    val hint = stringResource(Res.string.unavailable_go_offline_hint)
    AlertDialog(
        onDismissRequest = availability::dismiss,
        title = { Text(stringResource(Res.string.unavailable_title)) },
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
