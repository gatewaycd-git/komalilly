// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.users

import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.ButtonColors
import snd.komelia.ui.settings.server.LocalAdminServer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.ButtonDefaults
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_change_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_delete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_delete_button
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_delete_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_delete_confirm_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_latest_activity
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_latest_activity_none
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_users_roles
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import snd.komelia.DefaultDateTimeFormats.localDateTimeFormat
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.user.PasswordChangeDialog
import snd.komelia.ui.dialogs.user.UserAddDialog
import snd.komelia.ui.dialogs.user.UserEditDialog
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubRow
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.user.KomgaAuthenticationActivity
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserId

@Composable
fun UsersContent(
    currentUser: KomgaUser,
    users: Map<KomgaUser, KomgaAuthenticationActivity?>,
    onUserDelete: (KomgaUserId) -> Unit,
    onUserReloadRequest: () -> Unit,
) {
    // fork: one card group with a row per user, and Add user as the last row
    var showUserAddDialog by remember { mutableStateOf(false) }
    HubGroup {
        users.entries.forEachIndexed { index, (user, activity) ->
            if (index > 0) RowDivider()
            UserCard(
                currentUser = currentUser,
                user = user,
                latestActivity = activity,
                onUserDelete = onUserDelete,
                onUserReloadRequest = onUserReloadRequest,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    HubGroup {
        HubRow(
            title = stringResource(Res.string.settings_users_add),
            icon = Icons.Default.PersonAdd,
            onClick = { showUserAddDialog = true },
        )
    }
    if (showUserAddDialog) {
        UserAddDialog(onDismiss = { showUserAddDialog = false }, afterConfirm = onUserReloadRequest)
    }
}

@Composable
private fun UserCard(
    currentUser: KomgaUser,
    user: KomgaUser,
    latestActivity: KomgaAuthenticationActivity?,
    onUserDelete: (KomgaUserId) -> Unit,
    onUserReloadRequest: () -> Unit,
) {
    var expandActions by remember { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expandActions = !expandActions }
            .cursorForHand()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UserInfo(user, latestActivity, Modifier.weight(1f))
            Icon(
                if (expandActions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }


        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (expandActions) {
                UserRoles(user)

                UserActions(
                    currentUser = currentUser,
                    user = user,
                    onUserDelete = onUserDelete,
                    onUserReloadRequest = onUserReloadRequest
                )
            }
        }

    }
}

@Composable
private fun UserRoles(user: KomgaUser) {
    Column {
        Text(
            stringResource(Res.string.settings_users_roles),
            fontWeight = FontWeight.Bold
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            user.roles.forEach { role ->
                SuggestionChip(
                    onClick = {},
                    label = { Text(role) }
                )
            }
        }
    }
}

@Composable
private fun UserInfo(
    user: KomgaUser,
    latestActivity: KomgaAuthenticationActivity?,
    modifier: Modifier = Modifier,
) {
    val isAdmin = remember(user) { user.roleAdmin() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier,
    ) {
        // the same icon tile as the settings rows
        Box(
            Modifier.size(36.dp).clip(cornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isAdmin) Icons.Default.SupervisorAccount else Icons.Default.Person,
                null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }

        Column(Modifier.weight(1f)) {
            Text(user.email)

            val activityText = latestActivity?.let {
                stringResource(
                    Res.string.settings_users_latest_activity,
                    it.dateTime.toLocalDateTime(TimeZone.currentSystemDefault()).format(localDateTimeFormat)
                )
            } ?: stringResource(Res.string.settings_users_latest_activity_none)
            Text(
                activityText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

        }
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserActions(
    currentUser: KomgaUser,
    user: KomgaUser,
    onUserDelete: (KomgaUserId) -> Unit,
    onUserReloadRequest: () -> Unit,
) {
    val isSelf = remember { currentUser.id == user.id }

    var showEditDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val edit = stringResource(Res.string.settings_users_edit)
    val changePassword = stringResource(Res.string.settings_users_change_password)
    val delete = stringResource(Res.string.settings_users_delete)
    val deleteColors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    )
    SteadyRow(
        items = listOfNotNull(
            if (isSelf) null else userAction(Icons.Default.Edit, edit) { showEditDialog = true },
            userAction(Icons.Default.LockReset, changePassword) { showChangePasswordDialog = true },
            if (isSelf) null else userAction(Icons.Default.Delete, delete, deleteColors) { showDeleteDialog = true },
        ),
        gap = 10.dp,
    )

    if (showEditDialog) {
        UserEditDialog(user, onDismiss = { showEditDialog = false }, afterConfirm = onUserReloadRequest)
    }
    if (showChangePasswordDialog) {
        PasswordChangeDialog(
            serverUrl = LocalAdminServer.current,
            user = if (user.id != currentUser.id) user else null,
            onDismiss = { showChangePasswordDialog = false }
        )
    }

    if (showDeleteDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.settings_users_delete),
            body = stringResource(Res.string.settings_users_delete_confirm, user.email),
            confirmText = stringResource(Res.string.settings_users_delete_confirm_confirm, user.email),
            buttonConfirm = stringResource(Res.string.settings_users_delete_button),
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
            onDialogConfirm = { onUserDelete(user.id) },
            onDialogDismiss = { showDeleteDialog = false }
        )
    }

}
/** A button for a user: its icon and text, or the icon alone where the row has no room for every text. */
@Composable
private fun userAction(
    icon: ImageVector,
    label: String,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    onClick: () -> Unit,
): SteadyItem {
    val contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp)
    val modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
    return SteadyItem(
        short = {
            FilledTonalButton(onClick, modifier, colors = colors, contentPadding = contentPadding) { Icon(icon, label) }
        },
    ) {
        FilledTonalButton(onClick, modifier, colors = colors, contentPadding = contentPadding) {
            Icon(icon, null)
            Spacer(Modifier.width(10.dp))
            ChipText(label)
        }
    }
}
