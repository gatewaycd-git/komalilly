// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.wifi_only_notice_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.wifi_only_notice_open_setting
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.wifi_only_notice_text
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.wifi_only_notice_title
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.sync.model.DownloadEvent
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** One-shot request to draw attention to a setting when its page opens (the Wi-Fi only switch, from the notice). */
object SettingsHighlight {
    var wifiOnly by mutableStateOf(false)
}

/** Whether the device is on a metered (mobile data) network right now. Only Android downloads wait for Wi-Fi. */
@Composable
expect fun rememberMeteredNetworkCheck(): () -> Boolean

/**
 * When a download is queued on mobile data while "Download over Wi-Fi only" is on, say why it's waiting and offer the
 * setting. At most once a minute, so queuing a whole series shows it once.
 */
@Composable
fun WifiOnlyDownloadNotice(
    downloadEvents: SharedFlow<DownloadEvent>,
    wifiOnly: Flow<Boolean>,
    onOpenSetting: () -> Unit,
) {
    val isMetered = rememberMeteredNetworkCheck()
    var show by remember { mutableStateOf(false) }

    LaunchedEffect(downloadEvents) {
        var lastShown: TimeSource.Monotonic.ValueTimeMark? = null
        downloadEvents.filterIsInstance<DownloadEvent.BookDownloadQueued>().collect {
            val recently = lastShown?.let { mark -> mark.elapsedNow() < 1.minutes } ?: false
            if (!recently && wifiOnly.first() && isMetered()) {
                show = true
                lastShown = TimeSource.Monotonic.markNow()
            }
        }
    }

    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text(stringResource(Res.string.wifi_only_notice_title)) },
            text = { Text(stringResource(Res.string.wifi_only_notice_text)) },
            confirmButton = {
                TextButton(onClick = {
                    show = false
                    onOpenSetting()
                }) { Text(stringResource(Res.string.wifi_only_notice_open_setting)) }
            },
            dismissButton = {
                TextButton(onClick = { show = false }) { Text(stringResource(Res.string.wifi_only_notice_ok)) }
            },
        )
    }
}
