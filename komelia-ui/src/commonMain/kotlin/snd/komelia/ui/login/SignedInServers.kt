// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_switch_to
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_still_signed_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_use_other_servers
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.common.looks.OnLookColour
import snd.komelia.ui.common.looks.lookColour

/**
 * fork (several servers, step 1): on the welcome and sign-in pages, the other servers a sign-in is still kept for
 * (after logging out of the one shown): one tap switches to one, no password.
 */
@Composable
fun SignedInServers(servers: List<OfflineMediaServer>, onSwitch: (OfflineMediaServer) -> Unit) {
    if (servers.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.login_still_signed_in),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // every server is shown at once: several need no choosing, and the app opens on whichever answers
        val only = servers.singleOrNull()
        if (only != null) ContinueWith(only, onSwitch)
        else Button(onClick = { onSwitch(servers.first()) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.login_use_other_servers))
        }
    }
}

@Composable
private fun ContinueWith(server: OfflineMediaServer, onSwitch: (OfflineMediaServer) -> Unit) {
    val name = server.name ?: server.url.substringAfter("://").substringBefore("/")
    Button(
        onClick = { onSwitch(server) },
        colors = ButtonDefaults.buttonColors(
            containerColor = lookColour(server.colour, server.id.value),
            contentColor = OnLookColour,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(Res.string.accounts_switch_to, name)) }
}
