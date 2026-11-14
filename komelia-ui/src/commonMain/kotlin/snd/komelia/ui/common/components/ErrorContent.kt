// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.foundation.layout.width
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_title_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_retry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_back
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextAlign
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.waiting_page_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.waiting_page_title
import snd.komelia.ui.heartbeat.LocalServerAvailability
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_server_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_unknown
import org.jetbrains.compose.resources.stringResource
import snd.komelia.heartbeat.isServerUnreachable

@Composable
fun ErrorContent(
    exception: Throwable,
    onReload: (() -> Unit)? = null,
    onExit: (() -> Unit)? = null,
) {
    val unknownError = stringResource(Res.string.error_unknown)
    val serverUnreachable = stringResource(Res.string.error_server_unreachable)
    val messageString = remember(exception) {
        if (isServerUnreachable(exception)) return@remember serverUnreachable
        exception.message?.let { message -> "${exception::class.simpleName} $message" }
            ?: exception::class.simpleName ?: unknownError
    }
    ErrorContent(messageString, onReload, onExit)
}

/**
 * The text to show for a failed load: plain words when the server can't be reached, otherwise the error's
 * own message (or [fallback]).
 */
@Composable
fun errorMessage(exception: Throwable, fallback: String): String {
    if (isServerUnreachable(exception)) return stringResource(Res.string.error_server_unreachable)
    return exception.message ?: fallback
}

@Composable
fun ErrorContent(
    message: String,
    onReload: (() -> Unit)? = null,
    onExit: (() -> Unit)? = null,
) {
    // online but the server isn't answering: wait calmly instead of showing an error, and reload once it's back
    val availability = LocalServerAvailability.current
    val waiting = availability?.waiting?.collectAsState()?.value ?: false
    var waited by remember { mutableStateOf(false) }
    if (waiting) {
        waited = true
        WaitingForServerContent()
        return
    }
    LaunchedEffect(waited) {
        if (waited) {
            waited = false
            onReload?.invoke()
        }
    }
    ErrorBody(message, onReload, onExit)
}

@Composable
private fun WaitingForServerContent() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(20.dp))
            Text(stringResource(Res.string.waiting_page_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(Res.string.waiting_page_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ErrorBody(
    message: String,
    onReload: (() -> Unit)?,
    onExit: (() -> Unit)?,
) {
    // the same calm layout as the "Waiting for the server" page: icon, short title, the details, one clear action
    val serverUnreachable = message == stringResource(Res.string.error_server_unreachable)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                if (serverUnreachable) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(
                    if (serverUnreachable) Res.string.error_page_title_unreachable else Res.string.error_page_title
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onReload != null) {
                    FilledTonalButton(onClick = onReload) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.error_page_retry))
                    }
                }
                if (onExit != null) {
                    OutlinedButton(onClick = onExit) { Text(stringResource(Res.string.error_page_back)) }
                }
            }
        }
    }
}
