// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy_description
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.SwitchWithLabel

/** Settings › Downloads & offline: "Keep a copy of the Komga library list" (on by default). */
@Composable
fun KomgaCopySwitch(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 10.dp))
        SwitchWithLabel(
            checked = enabled,
            onCheckedChange = onChange,
            label = { Text(stringResource(Res.string.settings_offline_komga_copy)) },
            supportingText = {
                Text(
                    stringResource(Res.string.settings_offline_komga_copy_description),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
        )
    }
}
