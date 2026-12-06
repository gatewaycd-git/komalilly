// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import snd.komelia.ui.heartbeat.isServerUnreachable
import snd.komelia.ui.common.isLocalLibrary
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_menu_done
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_menu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next_count
import snd.komelia.ui.settings.offline.downloads.DEFAULT_KEEP_NEXT
import androidx.compose.material3.FilterChip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_keep_next
import snd.komelia.ui.common.components.SwitchWithLabel
import snd.komelia.ui.LocalViewModelFactory
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_unread_confirm
import org.jetbrains.compose.resources.pluralStringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_unread
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import snd.komelia.ui.common.components.RoundIconButton
import snd.komelia.ui.common.components.LocalFilesInfoButton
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
import snd.komelia.ui.dialogs.permissions.DownloadConfirmationDialog

/**
 * The series page's row of actions: [leading] (the Read button), then Download as a round icon with a menu
 * ("x of y downloaded", Download series, Download unread, Delete downloaded series) and [trailing] (Find details);
 * the experimental "keep next" switch under the row. Uses the same actions and confirmations as the series menu.
 */
@Composable
fun SeriesDownloadControls(
    series: KomeliaSeries,
    actions: SeriesMenuActions,
    downloadedBooksCount: Int?,
    unavailable: Boolean,
    modifier: Modifier = Modifier,
    /** fork: the Read button; on phones it takes the row's free width (Download and Find details at the end) */
    leading: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    below: @Composable () -> Unit = {},
) {
    // fork: a local series is its own files: nothing to download or delete
    val offered = LocalOfflineAvailable.current && downloadedBooksCount != null && !isLocalLibrary(series.libraryId)
    val downloaded = downloadedBooksCount ?: 0
    val isOffline = LocalOfflineMode.current.collectAsState().value
    // downloading needs the server
    val serverUnreachable = isServerUnreachable(series.libraryId)
    val canDownload = offered && !isOffline && !serverUnreachable && !unavailable && downloaded < series.booksCount
    val canDelete = offered && downloaded > 0
    // unread = not finished (unread or in progress); only offered when it differs from the whole series
    val unreadCount = series.booksUnreadCount + series.booksInProgressCount
    val canDownloadUnread = canDownload && actions.downloadUnread != null &&
            unreadCount > 0 && unreadCount < series.booksCount
    val keepNext = LocalViewModelFactory.current.getKeepNextDownloader()
    // experimental: only once switched on in Settings > Experimental
    val keepNextEnabled = keepNext?.enabled?.collectAsState()?.value == true
    val showKeepNext = offered && keepNext != null && keepNextEnabled && !isOffline && !unavailable

    var showDownloadUnreadDialog by remember { mutableStateOf(false) }
    if (showDownloadUnreadDialog) {
        DownloadConfirmationDialog(
            body = pluralStringResource(
                Res.plurals.series_download_unread_confirm,
                unreadCount,
                unreadCount,
                series.metadata.title
            ),
            onConfirm = { actions.downloadUnread?.invoke(series) },
            onDismiss = { showDownloadUnreadDialog = false }
        )
    }

    var showDownloadDialog by remember { mutableStateOf(false) }
    if (showDownloadDialog) {
        DownloadConfirmationDialog(
            body = stringResource(Res.string.series_download_confirm, series.metadata.title),
            onConfirm = { actions.download(series) },
            onDismiss = { showDownloadDialog = false }
        )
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

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Read, Download and Find details in one row; [below] (the title of the book Read opens) under it
        val phone = LocalWindowWidth.current == WindowSizeClass.COMPACT
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (phone) Modifier.fillMaxWidth() else Modifier,
        ) {
            if (phone) Box(Modifier.weight(1f)) { leading() } else leading()
            // fork (the user, 6 Dec): a local series has no Download menu; an (i) says why it can't be deleted here
            if (isLocalLibrary(series.libraryId)) LocalFilesInfoButton()
            if (canDownload || canDelete) {
                var menuOpen by remember { mutableStateOf(false) }
                val allDownloaded = downloaded >= series.booksCount
                Box {
                    RoundIconButton(
                        icon = if (allDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                        label = stringResource(
                            if (allDownloaded) Res.string.series_download_menu_done else Res.string.series_download_menu
                        ),
                        onClick = { menuOpen = true },
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (canDelete) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            Res.string.series_downloaded_count, downloaded, series.booksCount
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                enabled = false,
                                onClick = {},
                            )
                        }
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
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                },
                                onClick = { menuOpen = false; showDeleteDialog = true },
                            )
                        }
                    }
                }
            }
            trailing()
        }
        below()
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
    }
}
