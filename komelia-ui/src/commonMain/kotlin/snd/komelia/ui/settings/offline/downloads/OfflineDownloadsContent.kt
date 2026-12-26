// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.download_count
import snd.komelia.ui.theme.cornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import snd.komelia.offline.sync.DownloadsMover
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_downloads_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_location_holds_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_location_in_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_location_not_checked
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_kept
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_kept_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_kept_only
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moved_old_left
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_moving_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_move_downloads_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_move_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_storage_location_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_unreachable_timeout_auto
import androidx.compose.runtime.collectAsState
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.LocalPlatform
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_wifi_only_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_wifi_only
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_auto_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_check_outdated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_check_outdated_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_auto_offline_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_unreachable_timeout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_download_canceled
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_download_complete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_prefer_local_content
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_prefer_local_content_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_storage_location
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_storage_location_change
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_storage_location_reset
import io.github.vinceglb.filekit.PlatformFile
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.formatDecimal
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.common.components.DropdownChoiceMenu
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.common.components.SwitchWithLabel
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komga.client.book.KomgaBookId
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun OfflineDownloadsContent(
    preferLocalContent: Boolean,
    onPreferLocalContentChange: (Boolean) -> Unit,
    checkOutdatedDownloads: Boolean,
    onCheckOutdatedDownloadsChange: (Boolean) -> Unit,
    wifiOnlyDownloads: Boolean,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    autoOfflineOnStartup: Boolean,
    onAutoOfflineOnStartupChange: (Boolean) -> Unit,
    serverUnreachableTimeout: Int,
    onServerUnreachableTimeoutChange: (Int) -> Unit,
    storageLocation: PlatformFile?,
    /** fork: [storageLocation] is the app's own folder */
    storageIsInternal: Boolean = false,

    onStorageLocationChange: (PlatformFile) -> Unit,
    onStorageLocationReset: () -> Unit,
    moveDownloads: Boolean,
    onMoveDownloadsChange: (Boolean) -> Unit,
    moveProgress: DownloadsMover.Progress?,
    /** fork: why the folder last picked wasn't taken (said under the buttons) */
    locationRefused: OfflineDownloadsState.LocationRefusal? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchWithLabel(
            checked = preferLocalContent,
            onCheckedChange = onPreferLocalContentChange,
            label = { Text(stringResource(Res.string.settings_offline_mode_prefer_local_content)) },
            supportingText = {
                Text(
                    stringResource(Res.string.settings_offline_mode_prefer_local_content_description),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
        )
        SwitchWithLabel(
            checked = checkOutdatedDownloads,
            onCheckedChange = onCheckOutdatedDownloadsChange,
            label = { Text(stringResource(Res.string.settings_offline_mode_check_outdated)) },
            supportingText = {
                Text(
                    stringResource(Res.string.settings_offline_mode_check_outdated_description),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
        )
        // only Android downloads run on a schedule that can wait for Wi-Fi
        if (LocalPlatform.current == PlatformType.MOBILE) {
            // fork: three soft pulses behind the switch when the "waiting for Wi-Fi" notice sent you here
            val pulse = remember { Animatable(0f) }
            LaunchedEffect(SettingsHighlight.wifiOnly) {
                if (SettingsHighlight.wifiOnly) {
                    repeat(3) {
                        pulse.animateTo(1f, tween(450))
                        pulse.animateTo(0f, tween(450))
                    }
                    SettingsHighlight.wifiOnly = false
                }
            }
            SwitchWithLabel(
                modifier = Modifier.background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f * pulse.value),
                    cornerShape(12.dp),
                ),
                checked = wifiOnlyDownloads,
                onCheckedChange = onWifiOnlyDownloadsChange,
                label = { Text(stringResource(Res.string.settings_offline_mode_wifi_only)) },
                supportingText = {
                    Text(
                        stringResource(Res.string.settings_offline_mode_wifi_only_description),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
            )
        }
        HorizontalDivider()

        SwitchWithLabel(
            checked = autoOfflineOnStartup,
            onCheckedChange = onAutoOfflineOnStartupChange,
            label = { Text(stringResource(Res.string.settings_offline_mode_auto_offline)) },
            supportingText = {
                Text(
                    stringResource(Res.string.settings_offline_mode_auto_offline_description),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
        )

        val timeoutOptions = remember {
            listOf(
                LabeledEntry(15, "15 s"),
                LabeledEntry(30, "30 s"),
                LabeledEntry(60, "1 min"),
                LabeledEntry(120, "2 min"),
                LabeledEntry(300, "5 min"),
            )
        }
        DropdownChoiceMenu(
            selectedOption = timeoutOptions.firstOrNull { it.value == serverUnreachableTimeout }
                ?: LabeledEntry(serverUnreachableTimeout, "$serverUnreachableTimeout s"),
            options = timeoutOptions,
            onOptionChange = { onServerUnreachableTimeoutChange(it.value) },
            // says what actually happens at the timeout, which depends on the switch above
            label = {
                Text(
                    stringResource(
                        if (autoOfflineOnStartup) Res.string.settings_offline_mode_unreachable_timeout_auto
                        else Res.string.settings_offline_mode_unreachable_timeout
                    )
                )
            },
            inputFieldModifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider()

        if (storageLocation != null) {
            Column {
                Text(stringResource(Res.string.settings_offline_mode_storage_location))
                // fork: under its title like the other rows' descriptions (it sat indented on its own)
                Text(
                    rememberStorageLabel(storageLocation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        var showDirectoryPickerDialog by remember { mutableStateOf(false) }
        if (showDirectoryPickerDialog) {
            StoragePermissionRequestDialog { directory ->
                if (directory != null) {
                    onStorageLocationChange(directory)
                }
                showDirectoryPickerDialog = false
            }
        }
        if (LocalPlatform.current == PlatformType.MOBILE) Text(
            stringResource(Res.string.settings_offline_mode_storage_location_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { showDirectoryPickerDialog = true }) {
                Text(
                    stringResource(Res.string.settings_offline_mode_storage_location_change)
                )
            }
            // fork: nothing to reset while the downloads are in the app's own folder already
            Button(onClick = onStorageLocationReset, enabled = !storageIsInternal) {
                Text(stringResource(Res.string.settings_offline_mode_storage_location_reset))
            }
        }
        // fork (6 Dec): a folder in or around a local library isn't taken: said right under the buttons
        if (locationRefused != null) Text(
            when (locationRefused) {
                is OfflineDownloadsState.LocationRefusal.Overlaps ->
                    if (locationRefused.clash.holdsIt) stringResource(
                        Res.string.settings_offline_location_holds_library, locationRefused.clash.libraryName,
                    )
                    else stringResource(
                        Res.string.settings_offline_location_in_library, locationRefused.clash.libraryName,
                    )

                OfflineDownloadsState.LocationRefusal.CouldNotCheck ->
                    stringResource(Res.string.settings_offline_location_not_checked)
            },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        // fork: how the move is going, right under the buttons that started it
        if (moveProgress != null) {
            if (!moveProgress.finished) {
                Text(
                    stringResource(Res.string.settings_offline_moving_downloads, moveProgress.done, moveProgress.total)
                )
                if (moveProgress.total == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(
                    progress = { moveProgress.done / moveProgress.total.toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (moveProgress.total > 0) {
                val moved = pluralStringResource(Res.plurals.download_count, moveProgress.done, moveProgress.done)
                Text(
                    if (moveProgress.failed == 0) {
                        stringResource(Res.string.settings_offline_moved_downloads, moved)
                    } else pluralStringResource(
                        Res.plurals.settings_offline_moved_downloads_failed,
                        moveProgress.failed,
                        moved,
                        moveProgress.failed,
                    ),
                    color = if (moveProgress.failed == 0) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                )
            }
            if (moveProgress.finished && moveProgress.oldLeft > 0) Text(
                pluralStringResource(
                    Res.plurals.settings_offline_moved_old_left, moveProgress.oldLeft, moveProgress.oldLeft,
                ),
                color = MaterialTheme.colorScheme.error,
            )
            // fork (6 Dec): the removed servers' downloads kept as local libraries moved along
            if (moveProgress.finished && moveProgress.keptMoved > 0) Text(
                pluralStringResource(
                    // "too" only after the downloads' own line
                    if (moveProgress.total > 0) Res.plurals.settings_offline_moved_kept
                    else Res.plurals.settings_offline_moved_kept_only,
                    moveProgress.keptMoved,
                    moveProgress.keptMoved,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (moveProgress.finished && moveProgress.keptFailed > 0) Text(
                pluralStringResource(
                    Res.plurals.settings_offline_moved_kept_failed, moveProgress.keptFailed, moveProgress.keptFailed,
                ),
                color = MaterialTheme.colorScheme.error,
            )
        }
        // fork: move what's downloaded along with the location (on by default)
        SwitchWithLabel(
            checked = moveDownloads,
            onCheckedChange = onMoveDownloadsChange,
            label = { Text(stringResource(Res.string.settings_offline_move_downloads)) },
            supportingText = {
                Text(
                    stringResource(Res.string.settings_offline_move_downloads_description),
                    style = MaterialTheme.typography.labelMedium,
                )
            },
        )
    }
}

@Composable
internal expect fun rememberStorageLabel(file: PlatformFile): String