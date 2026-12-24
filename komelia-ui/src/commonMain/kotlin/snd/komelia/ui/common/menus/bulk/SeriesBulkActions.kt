// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.menus.bulk

import snd.komelia.ui.library.LocalLibraryKinds
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.ui.common.canEditAll
import snd.komelia.ui.common.isAdminOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_add_to_collection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_auto_identify
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_bulk_delete_confirm_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_bulk_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_confirm_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_delete_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_find_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_komf_auto_identify_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_komf_auto_identify_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_mark_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_mark_unread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.LocalKomfIntegration
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.collectionadd.AddToCollectionDialog
import snd.komelia.ui.dialogs.permissions.DownloadConfirmationDialog
import snd.komelia.ui.dialogs.series.edit.SeriesEditDialog
import snd.komelia.ui.dialogs.series.editbulk.SeriesBulkEditDialog
import snd.komf.api.KomfServerLibraryId
import snd.komf.api.KomfServerSeriesId
import snd.komf.client.KomfMetadataClient

@Composable
fun SeriesBulkActionsContent(
    series: List<KomeliaSeries>,
    compact: Boolean
) {
    val state = rememberSeriesBulkActionsState(series)
    BulkActionsButtonsLayout(state.buttons, compact)
    SeriesBulkActionDialogs(state = state)
}

@Composable
fun SeriesBulkActionDialogs(
    state: SeriesBulkActionsState,
) {
    val coroutineScope = rememberCoroutineScope()

    if (state.showAddToCollectionDialog) {
        AddToCollectionDialog(
            series = state.series,
            onDismissRequest = { state.showAddToCollectionDialog = false })
    }
    if (state.showEditDialog) {
        if (state.series.size == 1)
            SeriesEditDialog(series = state.series.first(), onDismissRequest = { state.showEditDialog = false })
        else
            SeriesBulkEditDialog(series = state.series, onDismissRequest = { state.showEditDialog = false })
    }

    if (state.showDeleteDownloadedDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.series_delete_confirm_title),
            body = pluralStringResource(
                Res.plurals.series_bulk_delete_confirm_body,
                state.notLocal.size,
                state.notLocal.size
            ) + leftOutNote(state.series.size - state.notLocal.size),
            onDialogConfirm = {
                coroutineScope.launch { state.actions.deleteDownloaded(state.notLocal) }
                state.showDeleteDownloadedDialog = false
            },
            onDialogDismiss = { state.showDeleteDownloadedDialog = false },
            buttonConfirmColor = MaterialTheme.colorScheme.errorContainer
        )
    }

    if (state.showKomfIdentifyDialog) {
        ConfirmationDialog(
            title = stringResource(Res.string.series_komf_auto_identify_title),
            body = pluralStringResource(
                Res.plurals.series_komf_auto_identify_body,
                state.series.size,
                state.series.size
            ),
            onDialogConfirm = {
                coroutineScope.launch { state.actions.komfIdentify(state.series) }
                state.showKomfIdentifyDialog = false
            },
            onDialogDismiss = { state.showKomfIdentifyDialog = false },
        )
    }

    // fork: Find details for the chosen series (a run over just those, with the review list)
    if (state.showFindDetailsDialog) {
        snd.komelia.ui.settings.finddetails.FindDetailsRunDialog(
            state.series,
            onDismiss = { state.showFindDetailsDialog = false },
        )
    }

    if (state.showDownloadDialog) {
        val bodyText = pluralStringResource(
            Res.plurals.series_bulk_download,
            state.notLocal.size,
            if (state.notLocal.size == 1) state.notLocal.first().metadata.title
            else state.notLocal.size
        )
        DownloadConfirmationDialog(
            body = bodyText,
            onConfirm = {
                coroutineScope.launch { state.actions.download(state.notLocal) }
            },
            onDismiss = { state.showDownloadDialog = false }
        )
    }

}

@Composable
fun rememberSeriesBulkActionsState(
    series: List<KomeliaSeries>,
): SeriesBulkActionsState {
    val coroutineScope = rememberCoroutineScope()
    val factory = LocalViewModelFactory.current
    val isOffline = LocalOfflineMode.current.collectAsState().value
    val isAdmin = isAdminOf(series.map { it.libraryId })
    val canEdit = canEditAll(series.map { it.libraryId })
    val isKomfEnabled = LocalKomfIntegration.current.collectAsState(false).value
    val offlineAvailable = LocalOfflineAvailable.current
    val findDetails = snd.komelia.ui.LocalFindDetailsAvailable.current
    val localIds = LocalLibraryKinds.current.localIds

    return remember(series, coroutineScope, isOffline, isAdmin, canEdit, isKomfEnabled, findDetails, localIds) {
        SeriesBulkActionsState(
            localIds = localIds,
            series = series,
            actions = factory.getSeriesBulkActions(),
            coroutineScope = coroutineScope,
            isOffline = isOffline,
            isAdmin = isAdmin,
            canEdit = canEdit,
            isKomfEnabled = isKomfEnabled,
            offlineAvailable = offlineAvailable,
            findDetails = findDetails,
        )
    }
}

data class SeriesBulkActionsState(
    val series: List<KomeliaSeries>,
    val actions: SeriesBulkActions,
    private val coroutineScope: CoroutineScope,
    private val isOffline: Boolean,
    private val isKomfEnabled: Boolean,
    private val isAdmin: Boolean,
    /** fork (23 Dec): the edit tools may be hidden in Settings; for one series they were, for several they weren't */
    private val canEdit: Boolean,
    private val offlineAvailable: Boolean,
    /** fork: Find details is part of this app (not the web app). */
    private val findDetails: Boolean = false,
    /** fork: local libraries' series are their own files: never downloaded or deleted from here */
    private val localIds: Set<KomgaLibraryId> = emptySet(),
) {
    /** fork: the selected series that are a server's (downloadable, their downloads deletable) */
    val notLocal = series.filter { it.libraryId !in localIds }

    var showAddToCollectionDialog by mutableStateOf(false)
    var showEditDialog by mutableStateOf(false)

    //    var showDeleteDialog by mutableStateOf(false)
    var showDeleteDownloadedDialog by mutableStateOf(false)
    var showKomfIdentifyDialog by mutableStateOf(false)
    var showDownloadDialog by mutableStateOf(false)
    var showFindDetailsDialog by mutableStateOf(false)

    val buttons = buildList {
        add(
            BulkActionButtonData(
                description = Res.string.series_mark_read,
                icon = Icons.Default.BookmarkAdd,
                onClick = { coroutineScope.launch { actions.markAsRead(series) } }
            )
        )
        add(
            BulkActionButtonData(
                description = Res.string.series_mark_unread,
                icon = Icons.Default.BookmarkRemove,
                onClick = { coroutineScope.launch { actions.markAsUnread(series) } }
            )
        )
        if (canEdit) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_edit,
                    icon = Icons.Default.Edit,
                    onClick = { showEditDialog = true }
                )
            )
        }
        if (!isOffline && isAdmin) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_add_to_collection,
                    icon = Icons.AutoMirrored.Default.PlaylistAdd,
                    onClick = { showAddToCollectionDialog = true }
                )
            )
        }

        if (!isOffline && offlineAvailable && notLocal.isNotEmpty()) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_download,
                    icon = Icons.Default.Download,
                    onClick = { showDownloadDialog = true }
                )
            )
        }

        if (isOffline && notLocal.isNotEmpty()) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_delete_downloaded,
                    icon = Icons.Default.Delete,
                    onClick = { showDeleteDownloadedDialog = true }
                )
            )
        }
        // fork: Find details needs the internet, and a Komga series' details are saved on the server
        if (findDetails && !isOffline) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_find_details,
                    icon = Icons.Default.ManageSearch,
                    onClick = { showFindDetailsDialog = true }
                )
            )
        }
        if (isKomfEnabled) {
            add(
                BulkActionButtonData(
                    description = Res.string.series_auto_identify,
                    icon = Icons.Default.Extension,
                    onClick = { showKomfIdentifyDialog = true }
                )
            )
        }
    }
}

data class SeriesBulkActions(
    val markAsRead: suspend (List<KomeliaSeries>) -> Unit,
    val markAsUnread: suspend (List<KomeliaSeries>) -> Unit,
    val delete: suspend (List<KomeliaSeries>) -> Unit,
    val download: suspend (List<KomeliaSeries>) -> Unit,
    val deleteDownloaded: suspend (List<KomeliaSeries>) -> Unit,
    val komfIdentify: suspend (List<KomeliaSeries>) -> Unit,
) {

    constructor(
        seriesApi: KomgaSeriesApi,
        komfClient: KomfMetadataClient,
        taskEmitter: OfflineTaskEmitter?,
        notifications: AppNotifications,
    ) : this(
        markAsRead = { series ->
            notifications.runCatchingToNotifications {
                series.forEach { seriesApi.markAsRead(it.id) }
            }

        },
        markAsUnread = { series ->
            notifications.runCatchingToNotifications {
                series.forEach { seriesApi.markAsUnread(it.id) }
            }
        },
        delete = { series ->
            notifications.runCatchingToNotifications {
                series.forEach { seriesApi.delete(it.id) }
            }
        },
        download = { series ->
            series.forEach { checkNotNull(taskEmitter).downloadSeries(it.id) }
        },
        deleteDownloaded = { series ->
            series.forEach { checkNotNull(taskEmitter).deleteSeries(it.id) }
        },
        // fork: a failure (Komf not reachable) shows as a message; uncaught, it closed the app
        komfIdentify = { series ->
            notifications.runCatchingToNotifications {
                series.forEach {
                    komfClient.matchSeries(
                        KomfServerLibraryId(it.libraryId.value),
                        KomfServerSeriesId(it.id.value),
                    )
                }
            }
        }
    )
}
