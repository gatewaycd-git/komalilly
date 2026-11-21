// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import snd.komelia.ui.heartbeat.LocalServerAvailability
import snd.komelia.ui.common.isLocalLibrary
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_menu_done
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.layout.Box
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next_count
import snd.komelia.ui.settings.offline.downloads.DEFAULT_KEEP_NEXT
import androidx.compose.material3.FilterChip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next
import snd.komelia.ui.common.components.SwitchWithLabel
import snd.komelia.ui.LocalViewModelFactory
import androidx.compose.foundation.layout.FlowRow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_unread_confirm
import org.jetbrains.compose.resources.pluralStringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_unread
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_confirm_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_confirm_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_downloaded_count
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.DownloadNotificationRequestDialog

/**
 * Series page counterpart of the book page's download buttons: how many books are downloaded, plus
 * "Download series" (while any book isn't downloaded) and "Delete downloaded series" (once any is).
 * Uses the same actions and confirmations as the series actions menu.
 */
@Composable
fun SeriesDownloadControls(
    series: KomeliaSeries,
    actions: SeriesMenuActions,
    downloadedBooksCount: Int?,
    unavailable: Boolean,
    modifier: Modifier = Modifier,
) {
    // fork: a local series is its own files: nothing to download or delete
    if (!LocalOfflineAvailable.current || downloadedBooksCount == null || isLocalLibrary(series.libraryId)) return
    val isOffline = LocalOfflineMode.current.collectAsState().value
    // downloading needs the server
    val serverUnreachable = LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false
    val canDownload = !isOffline && !serverUnreachable && !unavailable && downloadedBooksCount < series.booksCount
    val canDelete = downloadedBooksCount > 0
    // unread = not finished (unread or in progress); only offered when it differs from the whole series
    val unreadCount = series.booksUnreadCount + series.booksInProgressCount
    val canDownloadUnread = canDownload && actions.downloadUnread != null &&
            unreadCount > 0 && unreadCount < series.booksCount
    val keepNext = LocalViewModelFactory.current.getKeepNextDownloader()
    // experimental: only once switched on in Settings > Experimental
    val keepNextEnabled = keepNext?.enabled?.collectAsState()?.value == true
    val showKeepNext = keepNext != null && keepNextEnabled && !isOffline && !unavailable
    if (!canDownload && !canDelete && !showKeepNext) return

    var showDownloadUnreadDialog by remember { mutableStateOf(false) }
    if (showDownloadUnreadDialog) {
        var permissionRequested by remember { mutableStateOf(false) }
        DownloadNotificationRequestDialog { permissionRequested = true }
        if (permissionRequested) {
            ConfirmationDialog(
                pluralStringResource(
                    Res.plurals.series_download_unread_confirm,
                    unreadCount,
                    unreadCount,
                    series.metadata.title
                ),
                onDialogConfirm = { actions.downloadUnread?.invoke(series) },
                onDialogDismiss = { showDownloadUnreadDialog = false }
            )
        }
    }

    var showDownloadDialog by remember { mutableStateOf(false) }
    if (showDownloadDialog) {
        var permissionRequested by remember { mutableStateOf(false) }
        DownloadNotificationRequestDialog { permissionRequested = true }
        if (permissionRequested) {
            ConfirmationDialog(
                stringResource(Res.string.series_download_confirm, series.metadata.title),
                onDialogConfirm = { actions.download(series) },
                onDialogDismiss = { showDownloadDialog = false }
            )
        }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    if (showDeleteDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.series_delete_confirm_title),
            body = stringResource(Res.string.series_delete_confirm_body, series.metadata.title),
            onDialogConfirm = { actions.deleteDownloaded(series) },
            onDialogDismiss = { showDeleteDialog = false },
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer
        )
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showKeepNext && keepNext != null) {
            val keptCount = keepNext.keepSeries.collectAsState().value[series.id.value]
            val count = keptCount ?: DEFAULT_KEEP_NEXT
            SwitchWithLabel(
                checked = keptCount != null,
                onCheckedChange = { keepNext.setKeep(series.id, it, count) },
                label = { Text(pluralStringResource(Res.plurals.series_keep_next, count, count)) },
                supportingText = {
                    Text(
                        stringResource(Res.string.series_keep_next_description),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
            )
            // how many for this series, adjustable once it's on
            if (keptCount != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(Res.string.series_keep_next_count),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    for (n in 1..5) {
                        FilterChip(
                            selected = n == keptCount,
                            onClick = { keepNext.setKeep(series.id, true, n) },
                            label = { Text("$n") },
                        )
                    }
                }
            }
        }
        // one "Download" button with a menu instead of up to three buttons; the count sits next to it
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var menuOpen by remember { mutableStateOf(false) }
            val allDownloaded = downloadedBooksCount >= series.booksCount
            Box {
                ElevatedButton(onClick = { menuOpen = true }) {
                    Icon(
                        if (allDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (allDownloaded) Res.string.series_download_menu_done
                            else Res.string.series_download_menu
                        )
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (canDownload) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.series_download)) },
                            leadingIcon = { Icon(Icons.Default.Download, null) },
                            onClick = { menuOpen = false; showDownloadDialog = true },
                        )
                    }
                    if (canDownloadUnread) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.series_download_unread)) },
                            leadingIcon = { Icon(Icons.Default.Download, null) },
                            onClick = { menuOpen = false; showDownloadUnreadDialog = true },
                        )
                    }
                    if (canDelete) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(Res.string.series_delete_downloaded),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; showDeleteDialog = true },
                        )
                    }
                }
            }
            if (canDelete) {
                Text(
                    stringResource(Res.string.series_downloaded_count, downloadedBooksCount, series.booksCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
