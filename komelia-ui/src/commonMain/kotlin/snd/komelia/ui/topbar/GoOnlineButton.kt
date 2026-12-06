// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.CircularProgressIndicator
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_go_online
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_server_still_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_server_reachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.topbar_offline
import org.jetbrains.compose.resources.stringResource

/**
 * One-tap "Go online" button shown while offline. The caller checks the server first and stays offline if
 * it doesn't answer, so tapping it never leaves the user stuck on the login screen.
 *
 * @param serverReachable latest heartbeat result (display only), null when unknown.
 */
@Composable
fun GoOnlineButton(
    isChecking: Boolean,
    serverReachable: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedButton(
        onClick = onClick,
        enabled = !isChecking,
        modifier = modifier,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.errorContainer)
    ) {
        StatusIcon(isChecking, serverReachable)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.offline_go_online))
    }
}

/** Slim bar above the mobile bottom navigation: "Offline" status plus the [GoOnlineButton] action. */
@Composable
fun OfflineBanner(
    isChecking: Boolean,
    serverReachable: Boolean?,
    onGoOnline: () -> Unit,
    /** fork: the latest Go online found the server still not answering: said here, beside the button */
    stillUnreachable: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusIcon(isChecking = false, serverReachable = serverReachable)
        if (stillUnreachable) StillUnreachableText(Modifier.weight(1f))
        else Text(
            text = if (serverReachable == true)
                "${stringResource(Res.string.topbar_offline)} · ${stringResource(Res.string.offline_server_reachable)}"
            else stringResource(Res.string.topbar_offline),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onGoOnline, enabled = !isChecking) {
            if (isChecking) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(stringResource(Res.string.offline_go_online))
        }
    }
}

/** fork: "Server still unreachable, staying offline", beside Go online after it found the server still down. */
@Composable
fun StillUnreachableText(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.offline_server_still_unreachable),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier,
    )
}

@Composable
private fun StatusIcon(isChecking: Boolean, serverReachable: Boolean?) {
    when {
        isChecking -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        serverReachable == true -> Icon(Icons.Default.CloudQueue, null, Modifier.size(18.dp))
        else -> Icon(Icons.Default.CloudOff, null, Modifier.size(18.dp))
    }
}
