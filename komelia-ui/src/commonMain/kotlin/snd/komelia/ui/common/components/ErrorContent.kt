// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_sign_in
import snd.komelia.ui.error.rememberServerOf
import snd.komelia.ui.error.LocalSignInAgain
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_title_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_details
import snd.komelia.ui.error.plainError
import snd.komelia.technicalText
import snd.komelia.errorKind
import snd.komelia.ErrorKind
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.foundation.layout.imePadding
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_title_certificate
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_server_unreachable
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

private val CHECK_SIGN_IN_AFTER = 2.seconds

/** Komga's own sign-in ran out, or that of a service in front of it. */
private val SIGN_IN_HELPS = setOf(ErrorKind.SIGN_IN_REFUSED, ErrorKind.SIGN_IN_PAGE)

@Composable
fun ErrorContent(
    exception: Throwable,
    onReload: (() -> Unit)? = null,
    onExit: (() -> Unit)? = null,
) {
    val signIn = LocalSignInAgain.current
    val server = rememberServerOf(exception)
    val kind = errorKind(exception)
    val onSignIn = if (kind in SIGN_IN_HELPS && signIn != null) ({ signIn(server) }) else null
    ErrorPage(plainError(exception), technicalText(exception), kind, onReload, onExit, onSignIn)
}

@Composable
fun ErrorContent(
    message: String,
    onReload: (() -> Unit)? = null,
    onExit: (() -> Unit)? = null,
) = ErrorPage(message, details = null, ErrorKind.OWN_WORDS, onReload, onExit)

/** [message] in plain words; [details], the error as it is, is one tap away. */
@Composable
private fun ErrorPage(
    message: String,
    details: String?,
    kind: ErrorKind,
    onReload: (() -> Unit)?,
    onExit: (() -> Unit)?,
    onSignIn: (() -> Unit)? = null,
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
    // a request still on its way with a sign-in since renewed: looked at again, instead of staying here
    if (kind in SIGN_IN_HELPS && availability != null) LaunchedEffect(details) {
        delay(CHECK_SIGN_IN_AFTER)
        if (availability.signInWorks()) onReload?.invoke()
    }
    ErrorBody(message, details, kind, onReload, onExit, onSignIn)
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
    details: String?,
    kind: ErrorKind,
    onReload: (() -> Unit)?,
    onExit: (() -> Unit)?,
    onSignIn: (() -> Unit)?,
) {
    // the same calm layout as the "Waiting for the server" page: icon, short title, the details, one clear action
    val serverUnreachable = kind == ErrorKind.NO_ANSWER ||
        message == stringResource(Res.string.error_server_unreachable)
    MessagePage(
        icon = if (serverUnreachable) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
        title = stringResource(
            when {
                serverUnreachable -> Res.string.error_page_title_unreachable
                // fork (19 Dec): the certificate's problem is the page's message
                kind == ErrorKind.CERTIFICATE -> Res.string.error_page_title_certificate
                kind in SIGN_IN_HELPS -> Res.string.error_page_title_sign_in
                else -> Res.string.error_page_title
            }
        ),
        message = message,
        details = details,
    ) {
        if (onSignIn != null) {
            Button(onClick = onSignIn) { Text(stringResource(Res.string.servers_bar_sign_in)) }
        }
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

/** fork: a whole page that says one thing: [message] in plain words, what can be done, and [details] one tap away. */
@Composable
fun MessagePage(
    icon: ImageVector,
    title: String,
    message: String,
    details: String? = null,
    underDetails: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
    buttons: @Composable RowScope.() -> Unit,
) {
    var showDetails by remember { mutableStateOf(false) }
    // less the keyboard, which would lie over a field on the page
    Box(modifier = Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            content()
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), content = buttons)
            if (details != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(stringResource(Res.string.error_page_details))
                }
                if (showDetails) {
                    underDetails()
                    SelectionContainer {
                        Text(
                            details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            // several lines are a list of what was called, not a sentence
                            textAlign = if ('\n' in details) TextAlign.Start else TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
