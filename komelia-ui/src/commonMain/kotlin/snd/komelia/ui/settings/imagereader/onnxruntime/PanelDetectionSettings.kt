// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.imagereader.onnxruntime

import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_installed_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_downloading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_redownload
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.settings.hub.HubActionRow
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.updates.UpdateProgress

@Composable
fun PanelDetectionSettings(
    isDownloaded: Boolean,
    onDownloadRequest: () -> Flow<UpdateProgress>
) {
    var showDownloadDialog by remember { mutableStateOf(false) }
    if (showDownloadDialog) {
        DownloadDialog(
            headerText = stringResource(Res.string.settings_image_onnxruntime_panel_detection_downloading),
            onDownloadRequest = onDownloadRequest,
            onDismiss = { showDownloadDialog = false },
        )
    }

    // fork: a row of the Reading page's card group
    HubActionRow(
        stringResource(Res.string.settings_image_onnxruntime_panel_detection),
        if (isDownloaded) stringResource(Res.string.settings_image_onnxruntime_panel_detection_installed_desc)
        else stringResource(Res.string.settings_image_onnxruntime_panel_detection_desc),
    ) {
        FilledTonalButton(
            onClick = { showDownloadDialog = true },
            modifier = Modifier.cursorForHand()
        ) {
            Text(
                if (isDownloaded) stringResource(Res.string.settings_image_onnxruntime_panel_detection_redownload)
                else stringResource(Res.string.settings_image_onnxruntime_panel_detection_download)
            )
        }
    }
}

