// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.authactivity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_auth_activity_failed
import kotlinx.datetime.TimeZone.Companion.currentSystemDefault
import kotlinx.datetime.format
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import snd.komelia.DefaultDateTimeFormats.localDateTimeFormat
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.user.KomgaAuthenticationActivity

@Composable
fun AuthenticationActivityContent(
    activity: List<KomgaAuthenticationActivity>,
    forMe: Boolean,
    totalPages: Int,
    currentPage: Int,
    onPageChange: (Int) -> Unit,
) {
    // fork: one card group with a row per sign-in; page buttons only when there is more than one page
    HubGroup {
        activity.forEachIndexed { index, entry ->
            if (index > 0) RowDivider()
            AuthenticationActivityRow(activity = entry, showEmail = !forMe)
        }
    }
    if (totalPages > 1) Pagination(
        totalPages = totalPages,
        currentPage = currentPage,
        onPageChange = onPageChange,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).wrapContentWidth(Alignment.CenterHorizontally)
    )
}

@Composable
private fun AuthenticationActivityRow(
    activity: KomgaAuthenticationActivity,
    showEmail: Boolean,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // the same icon tile as the settings rows: a tick for a sign-in, a warning sign for a failed one
        val tile = if (activity.success) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.errorContainer
        val tint = if (activity.success) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onErrorContainer
        Box(
            Modifier.size(36.dp).clip(cornerShape(10.dp)).background(tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (activity.success) Icons.Default.Done else Icons.Default.Error,
                null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
        SelectionContainer(Modifier.weight(1f)) {
            Column {
                val formattedDate = remember(activity) {
                    activity.dateTime.toLocalDateTime(currentSystemDefault()).format(localDateTimeFormat)
                }
                Text(formattedDate)
                val email = activity.email
                if (showEmail && email != null) Text(email, style = MaterialTheme.typography.bodyMedium)
                if (!activity.success) Text(
                    activity.error ?: stringResource(Res.string.settings_auth_activity_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    listOf(activity.source, activity.ip, activity.userAgent)
                        .filter { !it.isNullOrBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
    }
}
