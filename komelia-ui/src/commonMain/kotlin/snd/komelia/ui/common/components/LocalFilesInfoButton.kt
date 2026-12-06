// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_files_info_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_files_info_label
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_files_info_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.dialogs.ConfirmationDialog

/**
 * fork (the user, 6 Dec): where a download's delete button would be, a local library's book or series has an (i)
 * saying why there is none: Komalilly never deletes your files, and how to take a book out yourself.
 */
@Composable
fun LocalFilesInfoButton() {
    var open by remember { mutableStateOf(false) }
    RoundIconButton(
        icon = Icons.Outlined.Info,
        label = stringResource(Res.string.local_files_info_label),
        onClick = { open = true },
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (open) ConfirmationDialog(
        title = stringResource(Res.string.local_files_info_title),
        body = stringResource(Res.string.local_files_info_body),
        buttonCancel = null,
        buttonConfirm = stringResource(Res.string.dialog_close),
        onDialogConfirm = { open = false },
        onDialogDismiss = { open = false },
    )
}
