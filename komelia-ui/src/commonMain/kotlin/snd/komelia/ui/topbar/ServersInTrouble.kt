// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_and
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_dismiss
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_one_down
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_several_down
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_sign_in_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_bar_try_again
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.common.components.TextButton

/** The names of servers there is something to say about, while at least one other answers. */
data class ServersInTrouble(
    val notAnswering: List<String> = emptyList(),
    val signInAgain: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = notAnswering.isEmpty() && signInAgain.isEmpty()
}

/** The quiet amber bar above the navigation naming the servers in trouble; gone until that changes once dismissed. */
@Composable
fun ServersInTroubleBar(
    servers: ServersInTrouble,
    onTryAgain: () -> Unit,
    onSignIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    val content = LocalTheme.current.colors.onWarning
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LocalTheme.current.colors.warning)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Default.SyncProblem, null, Modifier.size(18.dp), tint = content)
        Text(
            listOfNotNull(
                servers.notAnswering.takeIf { it.isNotEmpty() }?.let { downMessage(it) },
                servers.signInAgain.takeIf { it.isNotEmpty() }
                    ?.let { stringResource(Res.string.servers_bar_sign_in_again, names(it)) },
            ).joinToString(" "),
            style = MaterialTheme.typography.labelLarge,
            color = content,
            modifier = Modifier.weight(1f),
        )
        val colors = ButtonDefaults.textButtonColors(contentColor = content)
        if (servers.notAnswering.isNotEmpty()) TextButton(onClick = onTryAgain, colors = colors) {
            Text(stringResource(Res.string.servers_bar_try_again))
        }
        if (servers.signInAgain.isNotEmpty()) TextButton(onClick = onSignIn, colors = colors) {
            Text(stringResource(Res.string.servers_bar_sign_in))
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, stringResource(Res.string.servers_bar_dismiss), tint = content)
        }
    }
}

@Composable
private fun downMessage(servers: List<String>): String =
    if (servers.size == 1) stringResource(Res.string.servers_bar_one_down, servers.single())
    else stringResource(Res.string.servers_bar_several_down, names(servers))

/** "Heather", "Heather and Mint", "Heather, Iris and Mint". */
@Composable
private fun names(servers: List<String>): String =
    if (servers.size == 1) servers.single()
    else stringResource(Res.string.servers_and, servers.dropLast(1).joinToString(", "), servers.last())
