// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material3.Button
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

    onStorageLocationChange: (PlatformFile) -> Unit,
    onStorageLocationReset: () -> Unit,
    downloads: Collection<DownloadEvent>,
    onDownloadCancel: (KomgaBookId) -> Unit,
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
            SwitchWithLabel(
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
                Text(
                    rememberStorageLabel(storageLocation),
                    modifier = Modifier.padding(start = 10.dp),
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
            Button(onClick = onStorageLocationReset) { Text(stringResource(Res.string.settings_offline_mode_storage_location_reset)) }
        }

        HorizontalDivider()
        for (event in downloads) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(5.dp)
                    .fillMaxWidth()
            ) {
                when (event) {
                    is DownloadEvent.BookDownloadProgress -> DownloadProgress(event, onDownloadCancel)
                    is DownloadEvent.BookDownloadCompleted -> DownloadCompleted(event)
                    is DownloadEvent.BookDownloadError -> DownloadError(event)
                    is DownloadEvent.BookDownloadQueued -> {}
                }
            }
        }
    }
}

@Composable
private fun DownloadProgress(
    event: DownloadEvent.BookDownloadProgress,
    onCancel: (KomgaBookId) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DownloadProgressIndicator(event)
        IconButton(onClick = { onCancel(event.book.id) }) { Icon(Icons.Default.Cancel, null) }
    }
}

@Composable
private fun RowScope.DownloadProgressIndicator(
    event: DownloadEvent.BookDownloadProgress,
) {
    Column(modifier = Modifier.weight(1f)) {
        Text(event.book.metadata.title)
        if (event.total == 0L) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(
                progress = { event.completed / event.total.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )

            val totalMiB = remember(event.total) {
                (event.total.toFloat() / 1024 / 1024).formatDecimal(2)
            }
            val completedMiB = remember(event.completed) {
                (event.completed.toFloat() / 1024 / 1024).formatDecimal(2)
            }
            Text("${completedMiB}MiB / ${totalMiB}MiB")
        }
    }
}

@Composable
private fun DownloadCompleted(event: DownloadEvent.BookDownloadCompleted) {
    Column {
        Text(event.book.metadata.title)
        Text(stringResource(Res.string.settings_offline_mode_download_complete))
    }
}

@Composable
private fun DownloadError(event: DownloadEvent.BookDownloadError) {
    Column {
        Text(event.book?.metadata?.title ?: event.bookId.value)
        val errorMessage =
            if (event.error is CancellationException) stringResource(Res.string.settings_offline_mode_download_canceled)
            else "${event.error::class.simpleName}: ${event.error.message}"

        Text(errorMessage, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal expect fun rememberStorageLabel(file: PlatformFile): String