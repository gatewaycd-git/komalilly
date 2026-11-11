package snd.komelia.ui.heartbeat

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.Navigator
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_keep_waiting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_message_no_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * App-wide dialog driven by the server heartbeat: offers offline mode when the server stops answering.
 * Going back online is manual (the Go online button), so there's no "server is back" dialog.
 * Must be placed in the root navigator's content so it shows over every screen, including the reader.
 */
@Composable
fun ServerHeartbeatDialogs(state: ServerHeartbeatState, navigator: Navigator) {
    val heartbeat = state.state.collectAsState().value
    val coroutineScope = rememberCoroutineScope()

    if (heartbeat.serverUnreachable) {
        var canGoOffline by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) { canGoOffline = state.findOfflineUser() != null }
        val autoOffline = state.autoOffline.collectAsState(null).value ?: return
        val offlineAvailable = canGoOffline ?: return
        // with downloads and "Go offline automatically" on, the app already shows them by itself (and the
        // red bar says so); otherwise offer offline mode, or explain that there's nothing to fall back to
        if (offlineAvailable && autoOffline) return

        AlertDialog(
            onDismissRequest = state::keepWaiting,
            title = { Text(stringResource(Res.string.heartbeat_unreachable_title)) },
            text = {
                Text(
                    stringResource(
                        if (offlineAvailable) Res.string.heartbeat_unreachable_message
                        else Res.string.heartbeat_unreachable_message_no_offline
                    )
                )
            },
            confirmButton = {
                if (offlineAvailable) {
                    TextButton(onClick = { coroutineScope.launch { state.goOffline(navigator) } }) {
                        Text(stringResource(Res.string.heartbeat_go_offline))
                    }
                } else {
                    TextButton(onClick = state::keepWaiting) { Text(stringResource(Res.string.heartbeat_ok)) }
                }
            },
            dismissButton = {
                if (offlineAvailable) {
                    TextButton(onClick = state::keepWaiting) {
                        Text(stringResource(Res.string.heartbeat_keep_waiting))
                    }
                }
            },
        )
    }
}
