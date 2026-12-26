// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.menus

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_series_analysis
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.notice_series_refresh
import org.jetbrains.compose.resources.getString
import snd.komelia.ui.common.isAdminOf
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.common.isLocalLibrary
import snd.komelia.ui.common.canEdit
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.search.allOfBooks
import snd.komelia.komga.api.KomgaBookApi
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_menu
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_add_to_collection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_analyze
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_mark_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_mark_unread
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_confirm_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_confirm_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_refresh_metadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.LocalKomfIntegration
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.collectionadd.AddToCollectionDialog
import snd.komelia.ui.dialogs.komf.identify.KomfIdentifyDialog
import snd.komelia.ui.dialogs.komf.reset.KomfResetSeriesMetadataDialog
import snd.komelia.ui.dialogs.permissions.DownloadConfirmationDialog
import snd.komelia.ui.dialogs.series.edit.SeriesEditDialog

@Composable
fun SeriesActionsMenu(
    series: KomeliaSeries,
    actions: SeriesMenuActions,
    expanded: Boolean,
    showEditOption: Boolean,
    showDownloadOption: Boolean,
    onDismissRequest: () -> Unit,
) {
    val isAdmin = isAdminOf(series.libraryId)
    val hideLibraryTools = LocalHideLibraryTools.current
    val local = isLocalLibrary(series.libraryId)
    val isOffline = LocalOfflineMode.current.collectAsState().value

    var showDeleteDownloadedDialog by remember { mutableStateOf(false) }
    if (showDeleteDownloadedDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.series_delete_confirm_title),
            body = stringResource(Res.string.series_delete_confirm_body, series.metadata.title),
            onDialogConfirm = {
                actions.deleteDownloaded(series)
                onDismissRequest()

            },
            onDialogDismiss = {
                showDeleteDownloadedDialog = false
                onDismissRequest()
            },
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer
        )
    }

    var showEditDialog by remember { mutableStateOf(false) }
    if (showEditDialog) {
        SeriesEditDialog(series, onDismissRequest = {
            showEditDialog = false
            onDismissRequest()
        })
    }

    var showAddToCollectionDialog by remember { mutableStateOf(false) }
    if (showAddToCollectionDialog) {
        AddToCollectionDialog(
            series = listOf(series),
            onDismissRequest = {
                showAddToCollectionDialog = false
                onDismissRequest()
            })
    }
    // fork: Find details (always offered where it exists; it explains itself when it isn't set up)
    var showFindDetails by remember { mutableStateOf(false) }
    if (showFindDetails) {
        snd.komelia.ui.settings.finddetails.FindDetailsSheet(series, onDismiss = {
            showFindDetails = false
            onDismissRequest()
        })
    }

    var showDownloadDialog by remember { mutableStateOf(false) }
    if (showDownloadDialog) {

        DownloadConfirmationDialog(
            body = stringResource(Res.string.series_download_confirm, series.metadata.title),
            onConfirm = { actions.download(series) },
            onDismiss = { showDownloadDialog = false }
        )
    }

    val showDropdown =
        // fork: also the download dialogs (the menu stayed open behind them)
        expanded &&
                !showEditDialog &&
                !showAddToCollectionDialog &&
                !showDeleteDownloadedDialog &&
                !showDownloadDialog &&
                !showFindDetails
    DropdownMenu(
        expanded = showDropdown,
        onDismissRequest = onDismissRequest
    ) {
        // fork: Komga's own tools (analyze, refresh, collections) aren't for local series
        if (isAdmin && !isOffline && !local) {
            // fork: library maintenance tools, hidden unless Settings > Library & browsing says otherwise
            if (!hideLibraryTools) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.series_analyze)) },
                    onClick = {
                        actions.analyze(series)
                        onDismissRequest()
                    }
                )

                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.series_refresh_metadata)) },
                    onClick = {
                        actions.refreshMetadata(series)
                        onDismissRequest()
                    }
                )
            }

            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_add_to_collection)) },
                onClick = { showAddToCollectionDialog = true },
            )
        }

        val isRead = remember { series.booksReadCount == series.booksCount }
        val isUnread = remember { series.booksUnreadCount == series.booksCount }
        if (!isRead) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_mark_read)) },
                onClick = {
                    actions.markAsRead(series)
                    onDismissRequest()
                },
            )
        }

        if (!isUnread) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_mark_unread)) },
                onClick = {
                    actions.markAsUnread(series)
                    onDismissRequest()
                },
            )
        }

        if (showEditOption && canEdit(series.libraryId)) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_edit)) },
                onClick = { showEditDialog = true },
            )
        }

        if (snd.komelia.ui.LocalFindDetailsAvailable.current) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.find_details_menu)) },
                onClick = { showFindDetails = true },
            )
        }

        val offlineAvailable = LocalOfflineAvailable.current
        val downloadable = offlineAvailable && !local
        if (!isOffline && showDownloadOption && downloadable) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_download)) },
                onClick = { showDownloadDialog = true },
            )
        }

        if (isOffline && !local) {
            val deleteInteractionSource = remember { MutableInteractionSource() }
            val deleteIsHovered = deleteInteractionSource.collectIsHoveredAsState()
            val deleteColor =
                if (deleteIsHovered.value) Modifier.background(MaterialTheme.colorScheme.errorContainer)
                else Modifier
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.series_delete_downloaded)) },
                onClick = { showDeleteDownloadedDialog = true },
                modifier = Modifier
                    .hoverable(deleteInteractionSource)
                    .then(deleteColor)
            )

        }
    }
}

data class SeriesMenuActions(
    val analyze: (KomeliaSeries) -> Unit,
    val refreshMetadata: (KomeliaSeries) -> Unit,
    val addToCollection: (KomeliaSeries) -> Unit,
    val markAsRead: (KomeliaSeries) -> Unit,
    val markAsUnread: (KomeliaSeries) -> Unit,
    val delete: (KomeliaSeries) -> Unit,
    val download: (KomeliaSeries) -> Unit,
    val deleteDownloaded: (KomeliaSeries) -> Unit,
    /** Downloads the series' books that aren't read yet (unread or in progress); null when not available. */
    val downloadUnread: ((KomeliaSeries) -> Unit)? = null,
) {
    constructor(
        seriesApi: KomgaSeriesApi,
        notifications: AppNotifications,
        taskEmitter: OfflineTaskEmitter?,
        scope: CoroutineScope,
        bookApi: KomgaBookApi? = null,
    ) : this(
        analyze = {
            notifications.runCatchingToNotifications(scope) {
                seriesApi.analyze(it.id)
                notifications.add(AppNotification.Normal(getString(Res.string.notice_series_analysis)))
            }
        },
        refreshMetadata = {
            notifications.runCatchingToNotifications(scope) {
                seriesApi.refreshMetadata(it.id)
                notifications.add(AppNotification.Normal(getString(Res.string.notice_series_refresh)))
            }
        },
        addToCollection = { },
        markAsRead = {
            notifications.runCatchingToNotifications(scope) { seriesApi.markAsRead(it.id) }
        },
        markAsUnread = {
            notifications.runCatchingToNotifications(scope) { seriesApi.markAsUnread(it.id) }
        },
        delete = {
            notifications.runCatchingToNotifications(scope) { seriesApi.delete(it.id) }
        },
        download = { scope.launch { checkNotNull(taskEmitter).downloadSeries(it.id) } },
        deleteDownloaded = { scope.launch { checkNotNull(taskEmitter).deleteSeries(it.id) } },
        downloadUnread = if (bookApi == null || taskEmitter == null) null else { series ->
            notifications.runCatchingToNotifications(scope) {
                val books = bookApi.getBookList(
                    conditionBuilder = allOfBooks {
                        seriesId { isEqualTo(series.id) }
                        anyOf {
                            readStatus { isEqualTo(KomgaReadStatus.UNREAD) }
                            readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) }
                        }
                    },
                    pageRequest = KomgaPageRequest(unpaged = true),
                ).content
                books.filter { !it.downloaded }.forEach { taskEmitter.downloadBook(it.id) }
            }
        },
    )
}
