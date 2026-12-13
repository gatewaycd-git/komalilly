// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_passwords
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_passwords_forget
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_passwords_forget_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_passwords_forget_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_passwords_remembered
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.dialogs.ConfirmationDialog

/** Under the local libraries, once a protected book was opened: how many passwords are kept, and forgetting them. */
@Composable
internal fun BookPasswordsRow(vm: LocalLibrariesViewModel) {
    val count = vm.passwords.collectAsState().value
    var forgetting by remember { mutableStateOf(false) }
    if (count > 0) Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.book_passwords), style = MaterialTheme.typography.titleSmall)
            Text(
                pluralStringResource(Res.plurals.book_passwords_remembered, count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = { forgetting = true }) { Text(stringResource(Res.string.book_passwords_forget)) }
    }
    if (forgetting) ConfirmationDialog(
        title = stringResource(Res.string.book_passwords_forget_title),
        body = stringResource(Res.string.book_passwords_forget_body),
        buttonConfirm = stringResource(Res.string.book_passwords_forget),
        onDialogConfirm = { vm.forgetPasswords() },
        onDialogDismiss = { forgetting = false },
    )
}
