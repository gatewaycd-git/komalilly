// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.about

import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_clear
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_clear_ask
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_clear_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_closed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_none
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_started_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_times
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_version
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.faults_went_on
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import snd.komelia.DefaultDateTimeFormats.toSystemTimeString
import snd.komelia.faults.Fault
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.error.CopyButton
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.hub.HubGroup
import snd.komelia.ui.settings.hub.HubPanel
import snd.komelia.ui.settings.hub.RowDivider

/** Settings > Advanced > Problems: the last faults no code caught, to copy one when reporting it. Nothing is sent. */
class FaultsScreen : Screen {
    @Composable
    override fun Content() {
        val log = LocalViewModelFactory.current.getFaultLog()
        val scope = rememberCoroutineScope()
        var faults by remember { mutableStateOf<List<Fault>?>(null) }
        var clearFailed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { faults = withContext(Dispatchers.Default) { log.all() } }

        SettingsScreenContainer(stringResource(Res.string.faults_title)) {
            Text(stringResource(Res.string.faults_intro), style = MaterialTheme.typography.bodyMedium)
            val shown = faults ?: return@SettingsScreenContainer
            if (shown.isEmpty()) {
                Text(stringResource(Res.string.faults_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@SettingsScreenContainer
            }
            ClearButton {
                scope.launch {
                    val cleared = withContext(Dispatchers.Default) { log.clear() }
                    clearFailed = !cleared
                    if (cleared) faults = emptyList()
                }
            }
            if (clearFailed) Text(
                stringResource(Res.string.faults_clear_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            HubGroup {
                shown.forEachIndexed { i, fault ->
                    if (i > 0) RowDivider()
                    FaultEntry(fault)
                }
            }
        }
    }
}

@Composable
private fun ClearButton(onClear: () -> Unit) {
    var asks by remember { mutableStateOf(false) }
    FilledTonalButton(onClick = { asks = true }) { Text(stringResource(Res.string.faults_clear)) }
    if (asks) ConfirmationDialog(
        body = stringResource(Res.string.faults_clear_ask),
        buttonConfirm = stringResource(Res.string.faults_clear),
        onDialogDismiss = { asks = false },
        onDialogConfirm = onClear,
    )
}

@Composable
private fun FaultEntry(fault: Fault) {
    var showDetails by remember { mutableStateOf(false) }
    val outcome = when (fault.outcome) {
        Fault.Outcome.WENT_ON -> Res.string.faults_went_on
        Fault.Outcome.STARTED_AGAIN -> Res.string.faults_started_again
        Fault.Outcome.CLOSED -> Res.string.faults_closed
    }
    val time = fault.time.toSystemTimeString()
    val version = stringResource(Res.string.faults_version, fault.appVersion)
    HubPanel {
        Text(stringResource(outcome))
        Text(
            listOfNotNull(
                time,
                version,
                if (fault.times > 1) pluralStringResource(Res.plurals.faults_times, fault.times, fault.times) else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            TextButton(onClick = { showDetails = !showDetails }) {
                Text(stringResource(Res.string.error_page_details))
            }
            CopyButton(listOf(version, fault.system, time).filter { it.isNotEmpty() }.joinToString("\n") +
                "\n\n" + fault.details)
        }
        if (showDetails) SelectionContainer {
            Text(
                fault.details.replace("\t", "    "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
