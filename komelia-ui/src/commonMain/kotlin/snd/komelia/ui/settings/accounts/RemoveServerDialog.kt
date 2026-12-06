// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_body_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_body_none
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_delete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_delete_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_in_app_storage
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_keep
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_keep_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_remove_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_removing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_close
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.accounts.AccountsLibrariesViewModel.Removing

/**
 * fork (6 Dec): Remove on a server logged out of: with downloads, keep them as local libraries (chosen first) or
 * delete them. What goes wrong is said in the dialog, beside the buttons, and the dialog stays.
 */
@Composable
internal fun RemoveServerDialog(
    removing: Removing,
    onRemove: (keepDownloads: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val name = removing.server.name ?: removing.server.url.substringAfter("://").substringBefore('/')
    var keep by remember { mutableStateOf(true) }
    AppDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 600.dp),
        header = {
            Text(
                stringResource(Res.string.accounts_remove_title, name),
                fontSize = 20.sp,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
            )
        },
        content = {
            Column(
                Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (removing.hasDownloads) {
                    null -> CircularProgressIndicator(Modifier.size(24.dp))
                    false -> Text(stringResource(Res.string.accounts_remove_body_none))
                    true -> {
                        Text(stringResource(Res.string.accounts_remove_body_downloads))
                        Column(Modifier.selectableGroup()) {
                            Choice(
                                selected = keep,
                                enabled = !removing.working && !removing.gone,
                                title = stringResource(Res.string.accounts_remove_keep),
                                description = stringResource(Res.string.accounts_remove_keep_desc, name),
                                onSelect = { keep = true },
                            )
                            Choice(
                                selected = !keep,
                                enabled = !removing.working && !removing.gone,
                                title = stringResource(Res.string.accounts_remove_delete),
                                description = stringResource(Res.string.accounts_remove_delete_desc),
                                onSelect = { keep = false },
                            )
                        }
                        // fork (the user, 6 Dec): said, not pushed: safe from Remove, not from uninstalling
                        if (removing.goesWithTheApp) Text(
                            stringResource(Res.string.accounts_remove_in_app_storage),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (removing.error != null) Text(
                    removing.error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        controlButtons = {
            FlowRow(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Spacer(Modifier.weight(1f))
                if (removing.gone) {
                    TextButton(onClick = onDismiss, modifier = Modifier.cursorForHand()) {
                        Text(stringResource(Res.string.dialog_close))
                    }
                    return@FlowRow
                }
                if (removing.working) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(Res.string.accounts_removing), Modifier.padding(horizontal = 8.dp))
                }
                TextButton(onClick = onDismiss, enabled = !removing.working, modifier = Modifier.cursorForHand()) {
                    Text(stringResource(Res.string.dialog_cancel))
                }
                Spacer(Modifier.size(10.dp))
                val red = MaterialTheme.colorScheme.errorContainer
                FilledTonalButton(
                    onClick = { onRemove(keep) },
                    enabled = removing.hasDownloads != null && !removing.working,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = red,
                        contentColor = contentColorFor(red),
                    ),
                    modifier = Modifier.cursorForHand(),
                ) {
                    Text(stringResource(Res.string.accounts_remove))
                }
            }
        },
    )
}

@Composable
private fun Choice(
    selected: Boolean,
    enabled: Boolean,
    title: String,
    description: String,
    onSelect: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
