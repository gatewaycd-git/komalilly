// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.accounts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_komf_future
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_announcements
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_komf_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_server_auth_activity
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_server_general
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_server_media_management
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_server_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_navigation_server_users
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.settings.analysis.MediaAnalysisScreen
import snd.komelia.ui.settings.announcements.AnnouncementsScreen
import snd.komelia.ui.settings.authactivity.AuthenticationActivityScreen
import snd.komelia.ui.settings.server.ServerSettingsScreen
import snd.komelia.ui.settings.users.UsersScreen

/**
 * "Server settings" on a server's card, for its admins: folds out to that server's admin pages (several servers,
 * step 7; it was a section of Settings of its own).
 */
@Composable
internal fun ServerAdminSection(
    serverUrl: String,
    /** some of its books can't be read: marked on Media management */
    hasMediaErrors: Boolean,
    onOpened: () -> Unit,
) {
    val navigator = LocalNavigator.currentOrThrow
    var open by rememberSaveable(serverUrl) { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) onOpened() }
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Default.AdminPanelSettings, null, Modifier.size(20.dp))
            Text(
                stringResource(Res.string.settings_navigation_server_settings),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        AnimatedVisibility(open) {
            Column {
                val push: (Screen) -> Unit = { navigator.push(it) }
                AdminLine(stringResource(Res.string.settings_navigation_server_general)) {
                    push(ServerSettingsScreen(serverUrl))
                }
                AdminLine(stringResource(Res.string.settings_navigation_server_users)) { push(UsersScreen(serverUrl)) }
                AdminLine(
                    stringResource(Res.string.settings_navigation_server_media_management),
                    mark = if (hasMediaErrors) "!" else null,
                ) { push(MediaAnalysisScreen(serverUrl)) }
                AdminLine(stringResource(Res.string.settings_navigation_server_auth_activity)) {
                    push(AuthenticationActivityScreen(false, serverUrl))
                }
                AdminLine(stringResource(Res.string.settings_navigation_announcements)) {
                    push(AnnouncementsScreen(serverUrl))
                }
                // Komf (series details from online catalogues) is left for a later version
                Column(Modifier.padding(start = 32.dp, top = 10.dp, bottom = 4.dp).alpha(0.6f)) {
                    Text(
                        stringResource(Res.string.settings_navigation_komf_settings),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(stringResource(Res.string.settings_komf_future), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AdminLine(title: String, mark: String? = null, onClick: () -> Unit) {
    HorizontalDivider(Modifier.padding(start = 32.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(start = 32.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (mark != null) Text(mark, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 8.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
