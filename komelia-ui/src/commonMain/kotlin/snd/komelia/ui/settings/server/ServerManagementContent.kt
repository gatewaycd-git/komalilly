// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.settings.hub.GroupLabel
import snd.komelia.ui.settings.hub.HubActionRow
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.RowDivider

@Composable
fun ServerManagementContent(
    onScanAllLibraries: (deep: Boolean) -> Unit,
    onEmptyTrash: () -> Unit,
    onCancelAllTasks: () -> Unit,
    onShutdown: () -> Unit
) {
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var showShutdownDialog by remember { mutableStateOf(false) }

    // fork: a card group of action rows (strings moved to resources)
    GroupLabel(stringResource(Res.string.server_management_title))
    HubGroup {
        ActionRow(
            title = stringResource(Res.string.server_management_scan),
            description = stringResource(Res.string.server_management_scan_desc),
            buttonText = stringResource(Res.string.server_management_scan_button),
            level = WarningLevel.NORMAL,
            onClick = { onScanAllLibraries(false) }
        )
        RowDivider()
        ActionRow(
            title = stringResource(Res.string.server_management_deep_scan),
            description = stringResource(Res.string.server_management_deep_scan_desc),
            buttonText = stringResource(Res.string.server_management_deep_scan_button),
            level = WarningLevel.NORMAL,
            onClick = { onScanAllLibraries(true) }
        )
        RowDivider()
        ActionRow(
            title = stringResource(Res.string.server_management_empty_trash),
            description = stringResource(Res.string.server_management_empty_trash_desc),
            buttonText = stringResource(Res.string.server_management_empty_trash_button),
            level = WarningLevel.NORMAL,
            onClick = { showEmptyTrashDialog = true }
        )
        RowDivider()
        ActionRow(
            title = stringResource(Res.string.server_management_cancel_tasks),
            description = stringResource(Res.string.server_management_cancel_tasks_desc),
            buttonText = stringResource(Res.string.server_management_cancel_tasks_button),
            level = WarningLevel.WARNING,
            onClick = { onCancelAllTasks() }
        )
        RowDivider()
        ActionRow(
            title = stringResource(Res.string.server_management_shut_down),
            description = stringResource(Res.string.server_management_shut_down_desc),
            buttonText = stringResource(Res.string.server_management_shut_down_button),
            level = WarningLevel.DANGER,
            onClick = { showShutdownDialog = true }
        )
    }

    if (showEmptyTrashDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.server_management_empty_trash_dialog_title),
            body = stringResource(Res.string.server_management_empty_trash_dialog_body),
            buttonConfirm = stringResource(Res.string.server_management_empty_trash_button),
            buttonCancel = stringResource(Res.string.dialog_cancel),
            onDialogConfirm = onEmptyTrash,
            onDialogDismiss = { showEmptyTrashDialog = false }
        )
    }

    if (showShutdownDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.server_management_shut_down_dialog_title),
            body = stringResource(Res.string.server_management_shut_down_dialog_body),
            buttonConfirm = stringResource(Res.string.server_management_shut_down_dialog_confirm),
            buttonCancel = stringResource(Res.string.dialog_cancel),
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
            onDialogConfirm = onShutdown,
            onDialogDismiss = { showShutdownDialog = false }
        )
    }
}

@Composable
private fun ActionRow(
    title: String,
    description: String,
    buttonText: String,
    level: WarningLevel,
    onClick: () -> Unit
) {
    HubActionRow(title, description) {
        val colors = when (level) {
            WarningLevel.NORMAL -> ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )

            WarningLevel.WARNING -> ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )

            WarningLevel.DANGER -> ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        FilledTonalButton(
            onClick = onClick,
            colors = colors,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        ) {
            Text(buttonText)
        }
    }
}


private enum class WarningLevel {
    NORMAL,
    WARNING,
    DANGER
}
