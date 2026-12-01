// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.imagereader.onnxruntime

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_future
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_installed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_image_onnxruntime_panel_detection_installed_desc
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.settings.hub.GroupLabel
import snd.komelia.ui.settings.hub.HubActionRow
import snd.komelia.ui.settings.hub.HubGroup

/**
 * ONNX Runtime left for a later version, as Komf is: its group greyed out, which can't be used, and a note under it.
 * A panel model downloaded before keeps working, so the row still says when there is one.
 */
@Composable
fun OnnxRuntimeLaterSection(panelModelIsDownloaded: Boolean) {
    val description: StringResource
    val button: StringResource
    if (panelModelIsDownloaded) {
        description = Res.string.settings_image_onnxruntime_panel_detection_installed_desc
        button = Res.string.settings_image_onnxruntime_panel_detection_installed
    } else {
        description = Res.string.settings_image_onnxruntime_panel_detection_desc
        button = Res.string.settings_image_onnxruntime_panel_detection_download
    }
    Column(Modifier.alpha(0.38f)) {
        GroupLabel(stringResource(Res.string.settings_image_onnxruntime))
        Column(Modifier.semantics { disabled() }) {
            HubGroup {
                HubActionRow(
                    title = stringResource(Res.string.settings_image_onnxruntime_panel_detection),
                    description = stringResource(description),
                ) {
                    FilledTonalButton(onClick = {}, enabled = false) { Text(stringResource(button)) }
                }
            }
        }
    }
    Text(
        stringResource(Res.string.settings_image_onnxruntime_future),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}
