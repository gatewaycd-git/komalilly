// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.navigator.Navigator
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.SettingsScreen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_keep_waiting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_reading_notice_ask
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_reading_notice_auto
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

    // Don't interrupt: not over the settings (they work without the server), and not while reading a
    // downloaded book. The offer stays pending and shows once the user leaves (still only if the server is down).
    val inSettings = navigator.items.any { it is SettingsScreen || it is MobileSettingsScreen }
    val availability = LocalServerAvailability.current
    val readingBookId = availability?.readingBookId?.collectAsState()?.value
    var readingLocal by remember { mutableStateOf(false) }
    LaunchedEffect(readingBookId) { readingLocal = readingBookId != null && state.isLocal(readingBookId) }
    // reading a downloaded book when the server goes down: just a small notice, no dialog
    val readingQuietly = readingBookId != null && readingLocal
    val autoOfflineSetting = state.autoOffline.collectAsState(null).value
    val noticeAuto = stringResource(Res.string.heartbeat_reading_notice_auto)
    val noticeAsk = stringResource(Res.string.heartbeat_reading_notice_ask)
    LaunchedEffect(heartbeat.serverDown, readingQuietly) {
        if (heartbeat.serverDown && readingQuietly && state.findOfflineUser() != null) {
            state.notifyWhileReading(if (autoOfflineSetting == true) noticeAuto else noticeAsk)
        }
    }
    // fork (several servers, step 5): another server answers, so the app goes on and the bar says which one doesn't
    val goesOn = state.othersAnswer.collectAsState(false).value
    if (inSettings || readingQuietly || goesOn) return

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
