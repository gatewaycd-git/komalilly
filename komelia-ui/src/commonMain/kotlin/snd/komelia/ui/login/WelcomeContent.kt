// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_connect
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_use_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_whats_komga
import org.jetbrains.compose.resources.stringResource

private const val KOMGA_URL = "https://komga.org"

/**
 * First thing shown when there's no saved login (first launch, or after logging out of the last account),
 * instead of dropping straight into the server login form.
 */
@Composable
fun WelcomeContent(
    offlineIsAvailable: Boolean,
    onConnect: () -> Unit,
    onUseOffline: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp),
        )
        Text(
            stringResource(Res.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.welcome_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.welcome_connect))
        }
        if (offlineIsAvailable) {
            OutlinedButton(onClick = onUseOffline, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.welcome_use_offline))
            }
        }
        TextButton(onClick = { uriHandler.openUri(KOMGA_URL) }) {
            Text(stringResource(Res.string.welcome_whats_komga))
        }
    }
}
