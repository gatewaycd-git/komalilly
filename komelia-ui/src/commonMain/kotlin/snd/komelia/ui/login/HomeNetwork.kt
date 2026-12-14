// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_continue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_not_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_refused
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_title
import io.ktor.http.Url
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.AccessLocalNetworkRequestDialog
import snd.komelia.ui.platform.rememberOpenAppSettings

private val homeNames = listOf(".local", ".lan", ".home", ".internal", ".home.arpa", ".localdomain")

/**
 * Whether the server at [address] is on the home network by the look of it. From Android 17 on an app has to be allowed
 * to reach that. A name of one's own can lead there too, which only shows when the server can't be reached.
 */
internal fun isOnHomeNetwork(address: String): Boolean {
    val host = runCatching { Url(address).host }.getOrNull()?.trim('[', ']')?.trimEnd('.')?.lowercase() ?: return false
    if (host.isEmpty() || host == "localhost") return false
    if (':' in host) return host.startsWith("fc") || host.startsWith("fd") || host.take(3) in linkLocal
    val numbers = host.split('.').map { it.toIntOrNull() }
    if (numbers.size == 4 && null !in numbers) return isPrivate(numbers[0], numbers[1])
    return '.' !in host || homeNames.any { host.endsWith(it) }
}

/** fe80::/10 */
private val linkLocal = listOf("fe8", "fe9", "fea", "feb")

private fun isPrivate(first: Int?, second: Int?): Boolean = when (first) {
    10 -> true
    172 -> second in 16..31
    192 -> second == 168
    169 -> second == 254
    100 -> second in 64..127
    else -> false
}

/** Says why Android is about to ask, then lets it ask. "Not now" leaves everything as it is. */
@Composable
internal fun HomeNetworkRequest(onAnswer: (granted: Boolean) -> Unit, onDismiss: () -> Unit) {
    var explained by remember { mutableStateOf(false) }
    if (explained) AccessLocalNetworkRequestDialog(onAnswer)
    else ConfirmationDialog(
        title = stringResource(Res.string.home_network_title),
        body = stringResource(Res.string.home_network_body),
        buttonConfirm = stringResource(Res.string.home_network_continue),
        buttonCancel = stringResource(Res.string.home_network_not_now),
        dismissOnConfirm = false,
        onDialogConfirm = { explained = true },
        onDialogDismiss = onDismiss,
    )
}

/** Android asks only twice: after that the way on is its settings. */
@Composable
internal fun HomeNetworkRefused() {
    val openSettings = rememberOpenAppSettings()
    Column {
        Text(
            stringResource(Res.string.home_network_refused),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = openSettings) { Text(stringResource(Res.string.home_network_settings)) }
    }
}
