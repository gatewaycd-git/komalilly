// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.logs

import snd.komelia.ui.common.components.ChipText
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.TextButton
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_details
import snd.komelia.ui.error.plainErrorOfText
import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_delete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_delete_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_erros
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_info
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_offline_mode_logs_nothing_to_show
import org.jetbrains.compose.resources.stringResource
import snd.komelia.DefaultDateTimeFormats.toSystemTimeString
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komelia.ui.common.components.AppFilterChipDefaults
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.settings.offline.logs.OfflineLogsState.TaskTab

@Composable
fun OfflineLogsContent(
    logs: List<OfflineLogEntry>,
    totalPages: Int,
    currentPage: Int,
    onPageChange: (Int) -> Unit,
    selectedTab: TaskTab,
    onTabSelect: (TaskTab) -> Unit,
    onDelete: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        StatusFilters(selectedTab, onTabSelect, onDelete, canDelete = logs.isNotEmpty() || totalPages > 1)

        Pagination(
            totalPages = totalPages,
            currentPage = currentPage,
            onPageChange = onPageChange,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        if (logs.isEmpty()) {
            Text(stringResource(Res.string.settings_offline_mode_logs_nothing_to_show))
        } else {
            LogsContent(logs)

        }

        if (logs.size > 10) {
            Pagination(
                totalPages = totalPages,
                currentPage = currentPage,
                onPageChange = onPageChange,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun StatusFilters(
    selectedTab: TaskTab,
    onTabSelect: (TaskTab) -> Unit,
    onDelete: () -> Unit,
    /** fork: false with nothing to delete ("Nothing to show"): the button was there all the same */
    canDelete: Boolean = true,
) {
    // always there, so in one row in every language: the chips share what the button leaves
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tabs = listOf(
            TaskTab.ERROR to Res.string.settings_offline_mode_logs_erros,
            TaskTab.INFO to Res.string.settings_offline_mode_logs_info,
        )
        SteadyRow(
            items = tabs.map { (tab, label) ->
                SteadyItem {
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { onTabSelect(tab) },
                        label = { ChipText(stringResource(label)) },
                        colors = AppFilterChipDefaults.filterChipColors(),
                        border = null
                    )
                }
            },
            gap = 5.dp,
            modifier = Modifier.weight(1f),
        )

        var showDeleteDialog by remember { mutableStateOf(false) }
        FilledTonalButton(onClick = { showDeleteDialog = true }, enabled = canDelete) {
            ChipText(stringResource(Res.string.settings_offline_mode_logs_delete))
        }

        if (showDeleteDialog) {
            ConfirmationDialog(
                body = stringResource(Res.string.settings_offline_mode_logs_delete_confirm),
                onDialogDismiss = { showDeleteDialog = false },
                onDialogConfirm = onDelete
            )
        }
    }
}

@Composable
private fun LogsContent(logs: List<OfflineLogEntry>) {
    SelectionContainer {
        Column(
            modifier = Modifier
                .clip(cornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HorizontalDivider()
            for (task in logs) {
                LogEntryContent(task)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun LogEntryContent(logEntry: OfflineLogEntry) {
    Row(
        modifier = Modifier.padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(
            modifier = Modifier.weight(1f)
        ) {
            when (logEntry.type) {
                OfflineLogEntry.Type.DEBUG -> {}
                OfflineLogEntry.Type.INFO -> Text(logEntry.message)
                OfflineLogEntry.Type.ERROR -> ErrorEntry(logEntry.message)
            }
        }

        Text(logEntry.timestamp.toSystemTimeString())

    }
}

/**
 * fork: an error in plain words: what failed (the entry's first line) and why, with the error's own text behind
 * Details. It was shown as it is: a Ktor exception with the request and the server's raw JSON, in red.
 */
@Composable
private fun ErrorEntry(message: String) {
    val title = message.substringBefore('\n')
    val technical = message.substringAfter('\n', "").trim()
    var showDetails by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        if (technical.isNotEmpty()) {
            Text(
                plainErrorOfText(technical.lineSequence().first()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { showDetails = !showDetails }) {
                Text(stringResource(Res.string.error_page_details))
            }
            if (showDetails) Text(
                technical,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
