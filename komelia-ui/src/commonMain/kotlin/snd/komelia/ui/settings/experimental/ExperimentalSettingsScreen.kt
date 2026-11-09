// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.experimental

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_keep_next
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_keep_next_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.SwitchWithLabel
import snd.komelia.ui.settings.SettingsScreenContainer

/** Settings > Experimental: features that are off by default while they're being tried out. */
class ExperimentalSettingsScreen : Screen {
    @Composable
    override fun Content() {
        val keepNext = LocalViewModelFactory.current.getKeepNextDownloader()
        SettingsScreenContainer(stringResource(Res.string.experimental_title)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(Res.string.experimental_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (keepNext != null) {
                    SwitchWithLabel(
                        checked = keepNext.enabled.collectAsState().value,
                        onCheckedChange = keepNext::setEnabled,
                        label = { Text(stringResource(Res.string.experimental_keep_next)) },
                        supportingText = {
                            Text(
                                stringResource(Res.string.experimental_keep_next_description),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                    )
                }
            }
        }
    }
}
