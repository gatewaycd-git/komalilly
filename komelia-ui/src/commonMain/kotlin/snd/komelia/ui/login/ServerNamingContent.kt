// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_server_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_server_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_signed_in_to
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_signed_in_to_key
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_use
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.common.looks.NameColourPicker
import snd.komelia.ui.common.looks.TakenLook
import snd.komelia.ui.common.looks.rememberNameColourState

/**
 * fork (several servers, step 1): after signing in to a server for the first time, a name and colour for it: a
 * flower offered, spun again, or a name of your own. Never required: the flower offered is one tap away.
 */
@Composable
fun ServerNamingContent(
    server: OfflineMediaServer,
    taken: List<TakenLook>,
    onUse: (name: String, colour: Long) -> Unit,
) {
    val state = rememberNameColourState(currentName = null, currentColour = null, taken = taken)
    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.navigationBarsPadding().widthIn(max = 480.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                server.username?.let { stringResource(Res.string.looks_signed_in_to, server.url, it) }
                    ?: stringResource(Res.string.looks_signed_in_to_key, server.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.looks_name_server_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(Res.string.looks_name_server_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        NameColourPicker(state)
        Button(
            enabled = state.isValid,
            onClick = { onUse(state.name, state.colour) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(Res.string.looks_use, state.name)) }
    }
}
