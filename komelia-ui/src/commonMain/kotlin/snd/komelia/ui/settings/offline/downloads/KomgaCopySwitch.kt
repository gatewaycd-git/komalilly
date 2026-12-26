// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy_progress
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_komga_copy_series
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.komgacopy.KomgaCopySync
import snd.komelia.ui.common.components.SwitchWithLabel

/** Settings › Downloads & offline: "Keep a copy of the Komga library list" (on by default). */
@Composable
fun KomgaCopySwitch(enabled: Boolean, onChange: (Boolean) -> Unit, progress: KomgaCopySync.Progress?) {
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
        progress?.let { CopyProgress(it) }
    }
}

/** "Copying the Komga library list: 120 of 307 series", with a bar. */
@Composable
private fun CopyProgress(progress: KomgaCopySync.Progress) {
    val unit = when (progress.step) {
        KomgaCopySync.Step.SERIES -> Res.plurals.settings_offline_komga_copy_series
        KomgaCopySync.Step.BOOKS -> Res.plurals.settings_offline_komga_copy_books
    }
    val what = pluralStringResource(unit, progress.total, progress.done, progress.total)
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.settings_offline_komga_copy_progress, what),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        LinearProgressIndicator(
            progress = { if (progress.total > 0) progress.done.toFloat() / progress.total else 0f },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
