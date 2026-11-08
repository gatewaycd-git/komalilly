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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_go_online
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_keep_waiting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_server_back_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_server_back_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_stay_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_message_no_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_unreachable_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * App-wide dialogs driven by the server heartbeat. Must be placed in the root navigator's content so they
 * show over every screen, including the reader.
 */
@Composable
fun ServerHeartbeatDialogs(state: ServerHeartbeatState, navigator: Navigator) {
    val heartbeat = state.state.collectAsState().value
    val coroutineScope = rememberCoroutineScope()

    if (heartbeat.serverUnreachable) {
        var canGoOffline by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) { canGoOffline = state.findOfflineUser() != null }
        val offlineAvailable = canGoOffline ?: return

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

    if (heartbeat.serverBack) {
        AlertDialog(
            onDismissRequest = state::stayOffline,
            title = { Text(stringResource(Res.string.heartbeat_server_back_title)) },
            text = { Text(stringResource(Res.string.heartbeat_server_back_message)) },
            confirmButton = {
                TextButton(onClick = { coroutineScope.launch { state.goOnline(navigator) } }) {
                    Text(stringResource(Res.string.heartbeat_go_online))
                }
            },
            dismissButton = {
                TextButton(onClick = state::stayOffline) { Text(stringResource(Res.string.heartbeat_stay_offline)) }
            },
        )
    }
}
