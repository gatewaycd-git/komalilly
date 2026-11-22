// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.server

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import snd.komelia.ui.common.components.ElevatedButton
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_context_path
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_delete_empty_collections
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_delete_empty_read_lists
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_discard
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_group_address
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_group_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_group_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_port
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_remember_me_duration
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_remember_me_key
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_remember_me_key_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_requires_restart
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_save
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_task_pool_size
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_regen_all_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_regen_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_regen_if_bigger
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_regen_no
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_regen_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_server_thumbnail_size
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.OptionsStateHolder
import snd.komelia.ui.StateHolder
import snd.komelia.ui.common.components.DropdownChoiceMenu
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.common.components.withTextFieldNavigation
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.settings.hub.GroupLabel
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubPanel
import snd.komelia.ui.settings.hub.HubSwitchRow
import snd.komelia.ui.settings.hub.RowDivider
import snd.komelia.ui.strings.AppStrings
import snd.komelia.ui.strings.stringLabels
import snd.komga.client.settings.KomgaThumbnailSize

@Composable
fun ServerSettingsContent(
    deleteEmptyCollections: StateHolder<Boolean>,
    deleteEmptyReadLists: StateHolder<Boolean>,
    taskPoolSize: StateHolder<Int?>,
    rememberMeDurationDays: StateHolder<Int?>,
    renewRememberMeKey: StateHolder<Boolean>,
    serverPort: StateHolder<Int?>,
    configServerPort: Int,
    serverContextPath: StateHolder<String?>,
    thumbnailSize: OptionsStateHolder<KomgaThumbnailSize>,
    thumbnailSizeChanged: Boolean,
    onThumbnailRegenerate: (forBiggerResultOnly: Boolean) -> Unit,
    generalSettingsChanged: Boolean,
    onGeneralSettingsSave: () -> Unit,
    onGeneralSettingsDiscard: () -> Unit,

    onScanAllLibraries: (deep: Boolean) -> Unit,
    onEmptyTrash: () -> Unit,
    onCancelAllTasks: () -> Unit,
    onShutdown: () -> Unit
) {
    GeneralSettingsContent(
        deleteEmptyCollections = deleteEmptyCollections,
        deleteEmptyReadLists = deleteEmptyReadLists,
        taskPoolSize = taskPoolSize,

        rememberMeDurationDays = rememberMeDurationDays,
        renewRememberMeKey = renewRememberMeKey,
        serverPort = serverPort,
        configServerPort = configServerPort,
        serverContextPath = serverContextPath,
        thumbnailSize = thumbnailSize,
    )

    ChangesConfirmationButton(
        thumbnailSizeChanged = thumbnailSizeChanged,
        onThumbnailRegenerate = onThumbnailRegenerate,

        isChanged = generalSettingsChanged,
        onSave = onGeneralSettingsSave,
        onDiscard = onGeneralSettingsDiscard,
    )


    ServerManagementContent(
        onScanAllLibraries = onScanAllLibraries,
        onEmptyTrash = onEmptyTrash,
        onCancelAllTasks = onCancelAllTasks,
        onShutdown = onShutdown
    )

    Spacer(Modifier.height(24.dp))
}

@Composable
fun GeneralSettingsContent(
    deleteEmptyCollections: StateHolder<Boolean>,
    deleteEmptyReadLists: StateHolder<Boolean>,
    taskPoolSize: StateHolder<Int?>,
    rememberMeDurationDays: StateHolder<Int?>,
    renewRememberMeKey: StateHolder<Boolean>,
    serverPort: StateHolder<Int?>,
    configServerPort: Int,
    serverContextPath: StateHolder<String?>,
    thumbnailSize: OptionsStateHolder<KomgaThumbnailSize>,
) {
    // fork: card groups like the app's own settings pages; nothing is sent until Save changes
    GroupLabel(stringResource(Res.string.settings_server_group_library))
    HubGroup {
        HubPanel {
            DropdownChoiceMenu(
                selectedOption = LabeledEntry(
                    thumbnailSize.value,
                    stringResource(AppStrings.forThumbnailSize(thumbnailSize.value))
                ),
                options = stringLabels(thumbnailSize.options) { AppStrings.forThumbnailSize(it) },
                onOptionChange = { thumbnailSize.onValueChange(it.value) },
                label = { Text(stringResource(Res.string.settings_server_thumbnail_size)) },
                inputFieldModifier = Modifier.fillMaxWidth(),
            )
        }
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_server_delete_empty_collections),
            null,
            deleteEmptyCollections.value,
            deleteEmptyCollections.setValue,
        )
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_server_delete_empty_read_lists),
            null,
            deleteEmptyReadLists.value,
            deleteEmptyReadLists.setValue,
        )
        RowDivider()
        HubPanel {
            NumberField(
                value = taskPoolSize.value,
                onValueChange = taskPoolSize.setValue,
                label = stringResource(Res.string.settings_server_task_pool_size),
                supporting = taskPoolSize.errorMessage,
                isError = taskPoolSize.errorMessage != null,
            )
        }
    }

    GroupLabel(stringResource(Res.string.settings_server_group_sign_in))
    HubGroup {
        HubPanel {
            NumberField(
                value = rememberMeDurationDays.value,
                onValueChange = rememberMeDurationDays.setValue,
                label = stringResource(Res.string.settings_server_remember_me_duration),
                supporting = rememberMeDurationDays.errorMessage
                    ?: stringResource(Res.string.settings_server_requires_restart),
                isError = rememberMeDurationDays.errorMessage != null,
            )
        }
        RowDivider()
        HubSwitchRow(
            stringResource(Res.string.settings_server_remember_me_key),
            stringResource(Res.string.settings_server_remember_me_key_desc),
            renewRememberMeKey.value,
            renewRememberMeKey.setValue,
        )
    }

    GroupLabel(stringResource(Res.string.settings_server_group_address))
    HubGroup {
        HubPanel {
            Text(
                stringResource(Res.string.settings_server_requires_restart),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            NumberField(
                value = serverPort.value,
                onValueChange = serverPort.setValue,
                label = stringResource(Res.string.settings_server_port),
                placeholder = configServerPort.toString(),
            )
            TextField(
                value = serverContextPath.value ?: "",
                onValueChange = { serverContextPath.setValue(it) },
                label = { Text(stringResource(Res.string.settings_server_context_path)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().withTextFieldNavigation(),
            )
        }
    }
}

/** A whole-number field: empty means "not set" (null). */
@Composable
private fun NumberField(
    value: Int?,
    onValueChange: (Int?) -> Unit,
    label: String,
    supporting: String? = null,
    isError: Boolean = false,
    placeholder: String? = null,
) {
    TextField(
        value = value?.toString() ?: "",
        onValueChange = { newValue ->
            if (newValue.isBlank()) onValueChange(null)
            else newValue.toIntOrNull()?.let { onValueChange(it) }
        },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supporting?.let {
            { Text(it, color = if (isError) MaterialTheme.colorScheme.error else Color.Unspecified) }
        },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth().withTextFieldNavigation(),
    )
}


@Composable
fun ChangesConfirmationButton(
    thumbnailSizeChanged: Boolean,
    onThumbnailRegenerate: (forBiggerResultOnly: Boolean) -> Unit,

    isChanged: Boolean,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
) {
    var showThumbnailRegenerateDialog by remember { mutableStateOf(false) }
    if (showThumbnailRegenerateDialog) {
        ThumbRegenerationDialog(
            onThumbnailRegenerate = onThumbnailRegenerate,
            onDismiss = { showThumbnailRegenerateDialog = false }
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Spacer(Modifier.weight(1f))

        ElevatedButton(
            onClick = onDiscard,
            enabled = isChanged,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        ) {
            Text(stringResource(Res.string.settings_server_discard))
        }
        Spacer(Modifier.width(20.dp))

        FilledTonalButton(
            onClick = {
                if (thumbnailSizeChanged) showThumbnailRegenerateDialog = true
                onSave()
            },
            enabled = isChanged,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
        ) {
            Text(stringResource(Res.string.settings_server_save))
        }
    }

}

@Composable
private fun ThumbRegenerationDialog(
    onThumbnailRegenerate: (forBiggerResultOnly: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = stringResource(Res.string.settings_server_thumbnail_regen_title),
        body = stringResource(Res.string.settings_server_thumbnail_regen_body),
        buttonConfirm = stringResource(Res.string.settings_server_thumbnail_regen_if_bigger),
        buttonAlternate = stringResource(Res.string.settings_server_thumbnail_regen_all_books),
        buttonCancel = stringResource(Res.string.settings_server_thumbnail_regen_no),
        onDialogConfirm = { onThumbnailRegenerate(true) },
        onDialogConfirmAlternate = { onThumbnailRegenerate(false) },
        onDialogDismiss = onDismiss
    )

}
