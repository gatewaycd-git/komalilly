// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_copied
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_copy
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_message
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_message_part_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_open_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.crash_title_part_missing
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.Theme
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.MessagePage
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.TextButton

@Composable
fun ErrorView(
    exception: Throwable,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    ErrorView(
        stacktrace = exception.stackTraceToString(),
        isRestartable = exception !is NonRestartableException,
        onRestart = onRestart,
        onExit = onExit
    )
}

/**
 * Shown instead of the app when it had to stop: what happened and what to do in plain words, the [stacktrace] only
 * under "Details". Not [isRestartable]: a part of the app is missing, so opening it again wouldn't help.
 */
@Composable
fun ErrorView(
    stacktrace: String?,
    isRestartable: Boolean,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    val title = if (isRestartable) Res.string.crash_title else Res.string.crash_title_part_missing
    val message = if (isRestartable) Res.string.crash_message else Res.string.crash_message_part_missing
    MaterialTheme(colorScheme = Theme.DARK.colorScheme) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding()) {
                MessagePage(
                    icon = Icons.Default.ErrorOutline,
                    title = stringResource(title),
                    message = stringResource(message),
                    details = stacktrace?.replace("\t", "    "),
                    underDetails = { stacktrace?.let { CopyButton(it) } },
                ) {
                    if (isRestartable) FilledTonalButton(onClick = onRestart) {
                        Text(stringResource(Res.string.crash_open_again))
                    }
                    OutlinedButton(onClick = onExit) { Text(stringResource(Res.string.crash_close)) }
                }
            }
        }
    }
}

@Composable
internal fun CopyButton(text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    TextButton(
        onClick = {
            clipboard.setText(AnnotatedString(text))
            copied = true
        }
    ) {
        Text(stringResource(if (copied) Res.string.crash_copied else Res.string.crash_copy))
    }
}
