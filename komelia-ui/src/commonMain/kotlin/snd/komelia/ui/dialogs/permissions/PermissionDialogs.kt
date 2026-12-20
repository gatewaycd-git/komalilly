// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import snd.komelia.ui.dialogs.ConfirmationDialog
import io.github.vinceglb.filekit.PlatformFile


@Composable
expect fun DownloadNotificationRequestDialog(onComplete: (granted: Boolean) -> Unit)

/**
 * fork: "Download ...?" first, and only once confirmed the system's question about download notifications (it
 * came before the confirmation, so it was asked even when the download was then cancelled). The download starts
 * either way: notifications are only for its progress.
 */
@Composable
fun DownloadConfirmationDialog(body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var confirmed by remember { mutableStateOf(false) }
    if (!confirmed) {
        ConfirmationDialog(
            body = body,
            onDialogConfirm = { confirmed = true },
            onDialogDismiss = onDismiss,
            dismissOnConfirm = false,
        )
    } else {
        DownloadNotificationRequestDialog {
            onConfirm()
            onDismiss()
        }
    }
}

/**
 * Lets the user pick a folder the app may keep reading and writing after a restart. [startInDocuments] opens the
 * picker in Documents (where downloads have to live on Android); a local library folder can be anywhere. [startAt]
 * (fork, 19 Dec): a folder key to open the picker at instead (Android; one to choose again).
 */
@Composable
expect fun StoragePermissionRequestDialog(
    startInDocuments: Boolean = true,
    startAt: String? = null,
    onComplete: (directory: PlatformFile?) -> Unit,
)

@Composable
expect fun AccessLocalNetworkRequestDialog(onComplete: (granted: Boolean) -> Unit)

