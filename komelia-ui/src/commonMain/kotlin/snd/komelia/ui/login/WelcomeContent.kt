// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_intro_local
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_add_local_library
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_link
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_connect
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_skip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_use_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_whats_komga
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_open_local_libraries
import org.jetbrains.compose.resources.stringResource

// fork: also linked from Settings > Accounts & libraries
internal const val KOMGA_URL = "https://komga.org"

/**
 * First thing shown when there's no saved login (first launch, or after logging out of the last account),
 * instead of dropping straight into the server login form.
 */
@Composable
fun WelcomeContent(
    offlineIsAvailable: Boolean,
    onConnect: () -> Unit,
    onUseOffline: () -> Unit,
    /** fork: adds a local library (a folder on this device) and opens the app without a server */
    onAddLocalLibrary: (() -> Unit)? = null,
    /** fork: opens the app on this device's local libraries; null when there are none */
    onOpenLocalLibraries: (() -> Unit)? = null,
    /** fork (several servers, step 1): the other servers still signed in, one tap to switch to */
    otherServers: (@Composable () -> Unit)? = null,
    /** fork (27 Dec, the user): into the app without a server or a library; null: it's open some other way already */
    onSkip: (() -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // the Komalilly mark: the lily bud cut out of an accent-coloured disc, like the app icon
        Box(
            modifier = Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
        ) {
            Icon(
                painterResource(Res.drawable.komalilly_mark),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            stringResource(Res.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(if (onAddLocalLibrary != null) Res.string.welcome_intro_local else Res.string.welcome_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        otherServers?.invoke()
        val connect: @Composable RowScope.() -> Unit = { Text(stringResource(Res.string.welcome_connect)) }
        // one filled button on the page: the servers still signed in, when there are any
        if (otherServers != null) OutlinedButton(onConnect, Modifier.fillMaxWidth(), content = connect)
        else Button(onConnect, Modifier.fillMaxWidth(), content = connect)
        onOpenLocalLibraries?.let { open ->
            OutlinedButton(onClick = open, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Folder, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.login_open_local_libraries))
            }
        }
        onAddLocalLibrary?.let { add ->
            OutlinedButton(onClick = add, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CreateNewFolder, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.welcome_add_local_library))
            }
        }
        if (offlineIsAvailable) {
            OutlinedButton(onClick = onUseOffline, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.welcome_use_offline))
            }
        }
        // fork: "How local libraries work" next to "What's Komga?" (one under the other when they don't fit)
        var showLocalHelp by remember { mutableStateOf(false) }
        SteadyRow(
            items = listOfNotNull(
                SteadyItem {
                    TextButton(onClick = { uriHandler.openUri(KOMGA_URL) }) {
                        ChipText(stringResource(Res.string.welcome_whats_komga))
                    }
                },
                if (onAddLocalLibrary != null) SteadyItem {
                    TextButton(onClick = { showLocalHelp = true }) {
                        ChipText(stringResource(Res.string.local_help_link))
                    }
                } else null,
            ),
            gap = 0.dp,
            alignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        )
        onSkip?.let { skip -> TextButton(onClick = skip) { Text(stringResource(Res.string.welcome_skip)) } }
        if (showLocalHelp) LocalLibrariesHelpDialog(onDismiss = { showLocalHelp = false })
    }
}
