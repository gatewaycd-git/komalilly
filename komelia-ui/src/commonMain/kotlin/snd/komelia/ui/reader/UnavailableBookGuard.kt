// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_unavailable_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_unavailable_message_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_unavailable_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.heartbeat.isServerUnreachable
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.heartbeat.ServerHeartbeatState
import snd.komga.client.book.KomgaBookId

/**
 * Stops a reader from dead-ending on a connection error: when a book isn't on the device and the server
 * can't be reached, the reader shows [UnavailableBookDialog] (go back, or go offline) instead of loading.
 * Also catches load errors that turn out to be the server being unreachable.
 */
class UnavailableBookGuard(private val actions: ServerHeartbeatState?) {
    var visible by mutableStateOf(false)
        private set
    var canGoOffline by mutableStateOf(false)
        private set

    /** Whether the book can't be opened right now; shows the dialog if so. Checks before loading anything. */
    suspend fun blocks(bookId: KomgaBookId): Boolean {
        val actions = actions ?: return false
        if (!actions.isBookUnavailable(bookId)) return false
        show()
        return true
    }

    /** Shows the dialog when a reader's load failed because the server is unreachable. */
    suspend fun onLoadError(error: Throwable) {
        if (actions != null && isServerUnreachable(error)) show()
    }

    fun hide() {
        visible = false
    }

    internal suspend fun goOffline(navigator: cafe.adriel.voyager.navigator.Navigator) {
        actions?.goOffline(navigator)
    }

    private suspend fun show() {
        canGoOffline = actions?.findOfflineUser() != null
        visible = true
    }
}

@Composable
fun rememberUnavailableBookGuard(): UnavailableBookGuard {
    val viewModelFactory = LocalViewModelFactory.current
    return remember { UnavailableBookGuard(viewModelFactory.getServerHeartbeatState()) }
}

/** @param onBack leaves the reader, e.g. back to the book page. */
@Composable
fun UnavailableBookDialog(guard: UnavailableBookGuard, onBack: () -> Unit) {
    if (!guard.visible) return
    val coroutineScope = rememberCoroutineScope()
    val navigator = LocalNavigator.currentOrThrow
    val back = {
        guard.hide()
        onBack()
    }

    AlertDialog(
        onDismissRequest = back,
        title = { Text(stringResource(Res.string.reader_unavailable_title)) },
        text = {
            Text(
                stringResource(
                    if (guard.canGoOffline) Res.string.reader_unavailable_message_offline
                    else Res.string.reader_unavailable_message
                )
            )
        },
        confirmButton = {
            TextButton(onClick = back) { Text(stringResource(Res.string.heartbeat_ok)) }
        },
        dismissButton = {
            if (guard.canGoOffline) {
                TextButton(onClick = {
                    guard.hide()
                    // offline mode restarts from the login screen on the root navigator
                    val root = generateSequence(navigator) { it.parent }.last()
                    coroutineScope.launch { guard.goOffline(root) }
                }) { Text(stringResource(Res.string.heartbeat_go_offline)) }
            }
        },
    )
}
