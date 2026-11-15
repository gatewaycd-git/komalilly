// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.permissions

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile


@Composable
expect fun DownloadNotificationRequestDialog(onComplete: (granted: Boolean) -> Unit)

/**
 * Lets the user pick a folder the app may keep reading and writing after a restart. [startInDocuments] opens the
 * picker in Documents (where downloads have to live on Android); a local library folder can be anywhere.
 */
@Composable
expect fun StoragePermissionRequestDialog(
    startInDocuments: Boolean = true,
    onComplete: (directory: PlatformFile?) -> Unit,
)

@Composable
expect fun AccessLocalNetworkRequestDialog(onComplete: (granted: Boolean) -> Unit)

