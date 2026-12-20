// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.Theme
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.platform.ConfigurePlatformTheme

/** Which of the app's saved-data files is damaged (the app's StoredData, by name). */
enum class DamagedFile { APP, OFFLINE, OPENED_FILES }

/** A kind of saved data, as a repair reports it (the app's DataGroup, by name). */
enum class DataKind {
    SETTINGS, READER_SETTINGS, FONTS, FIND_DETAILS, SERVERS, BOOKS, LOCAL_LIBRARIES, PROGRESS, WAITING, LOG, OTHER
}

/** What a repair saved: the kinds of data that came through whole, in part, or not at all. */
data class RepairOutcome(
    val keptAt: String,
    val whole: List<DataKind>,
    val part: List<DataKind>,
    val none: List<DataKind>,
)

private sealed interface Step {
    data object Asking : Step
    data object Repairing : Step
    data class Done(val outcome: RepairOutcome) : Step
    data class Failed(val error: Throwable) : Step
}

/**
 * fork (19 Dec, integration-test review): shown instead of the app when one of its saved-data files (a database) is
 * damaged. It says which, offers the repair ([repair]: the damaged file kept, a new one with everything that could be
 * read), then says what came through. [onNotNow] is offered only where the app can start without it (damage found
 * while it was in use: the file still opens).
 */
@Composable
fun DamagedDataView(
    file: DamagedFile,
    noticedWhileRunning: Boolean,
    technicalDetails: String,
    repair: suspend () -> RepairOutcome,
    onContinue: () -> Unit,
    onNotNow: (() -> Unit)?,
    onExit: () -> Unit,
) {
    var step by remember { mutableStateOf<Step>(Step.Asking) }
    val scope = rememberCoroutineScope()
    val startRepair: () -> Unit = {
        step = Step.Repairing
        scope.launch {
            step = try {
                Step.Done(repair())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Step.Failed(e)
            }
        }
    }
    var showDetails by remember { mutableStateOf(false) }

    // fork (20 Dec): the page is always dark; the status bar icons followed the device theme (dark on dark)
    ConfigurePlatformTheme(Theme.DARK)
    MaterialTheme(colorScheme = Theme.DARK.colorScheme) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.safeDrawingPadding()
                    .padding(24.dp)
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                when (val current = step) {
                    Step.Asking -> Asking(file, noticedWhileRunning, startRepair, onNotNow, onExit)
                    Step.Repairing -> Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text(
                            stringResource(Res.string.damaged_repairing),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }

                    is Step.Done -> Repaired(current.outcome, onContinue)
                    is Step.Failed -> {
                        Text(stringResource(Res.string.damaged_title), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(Res.string.damaged_repair_failed, plainError(current.error)))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = startRepair) { Text(stringResource(Res.string.damaged_try_again)) }
                            TextButton(onClick = onExit) { Text(stringResource(Res.string.data_copy_exit)) }
                        }
                    }
                }
                if (step != Step.Repairing) {
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(stringResource(Res.string.error_page_details))
                    }
                    if (showDetails) SelectionContainer {
                        val failed = (step as? Step.Failed)?.error?.stackTraceToString()
                        Text(
                            (failed ?: technicalDetails).replace("\t", "    "),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Asking(
    file: DamagedFile,
    noticedWhileRunning: Boolean,
    onRepair: () -> Unit,
    onNotNow: (() -> Unit)?,
    onExit: () -> Unit,
) {
    Text(stringResource(Res.string.damaged_title), style = MaterialTheme.typography.headlineSmall)
    Text(
        stringResource(
            when (file) {
                DamagedFile.APP -> Res.string.damaged_app
                DamagedFile.OFFLINE -> Res.string.damaged_offline
                DamagedFile.OPENED_FILES -> Res.string.damaged_opened_files
            }
        )
    )
    if (noticedWhileRunning) Text(stringResource(Res.string.damaged_noticed))
    Text(stringResource(Res.string.damaged_what_repair_does))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onRepair) { Text(stringResource(Res.string.damaged_repair)) }
        if (onNotNow != null) OutlinedButton(onClick = onNotNow) { Text(stringResource(Res.string.damaged_not_now)) }
        TextButton(onClick = onExit) { Text(stringResource(Res.string.data_copy_exit)) }
    }
}

@Composable
private fun Repaired(outcome: RepairOutcome, onContinue: () -> Unit) {
    Text(stringResource(Res.string.damaged_repaired), style = MaterialTheme.typography.headlineSmall)
    if (outcome.part.isEmpty() && outcome.none.isEmpty()) {
        Text(stringResource(Res.string.damaged_nothing_lost))
    } else {
        if (outcome.none.isNotEmpty()) Text(stringResource(Res.string.damaged_none, kinds(outcome.none)))
        if (outcome.part.isNotEmpty()) Text(stringResource(Res.string.damaged_part, kinds(outcome.part)))
        if (outcome.whole.isNotEmpty()) Text(stringResource(Res.string.damaged_whole, kinds(outcome.whole)))
        val missing = outcome.part + outcome.none
        if (DataKind.SERVERS in missing) Text(stringResource(Res.string.damaged_servers_lost))
        if (DataKind.BOOKS in missing) Text(stringResource(Res.string.damaged_books_lost))
        if (DataKind.LOCAL_LIBRARIES in missing) Text(stringResource(Res.string.damaged_local_lost))
        if (DataKind.PROGRESS in missing) Text(stringResource(Res.string.damaged_progress_lost))
    }
    Text(stringResource(Res.string.damaged_kept_at, outcome.keptAt), style = MaterialTheme.typography.bodySmall)
    Button(onClick = onContinue) { Text(stringResource(Res.string.damaged_continue)) }
}

@Composable
private fun kinds(kinds: List<DataKind>): String = kinds.map { stringResource(words(it)) }.joinToString(", ")

private fun words(kind: DataKind): StringResource = when (kind) {
    DataKind.SETTINGS -> Res.string.damaged_kind_settings
    DataKind.READER_SETTINGS -> Res.string.damaged_kind_reader_settings
    DataKind.FONTS -> Res.string.damaged_kind_fonts
    DataKind.FIND_DETAILS -> Res.string.damaged_kind_find_details
    DataKind.SERVERS -> Res.string.damaged_kind_servers
    DataKind.BOOKS -> Res.string.damaged_kind_books
    DataKind.LOCAL_LIBRARIES -> Res.string.damaged_kind_local_libraries
    DataKind.PROGRESS -> Res.string.damaged_kind_progress
    DataKind.WAITING -> Res.string.damaged_kind_waiting
    DataKind.LOG -> Res.string.damaged_kind_log
    DataKind.OTHER -> Res.string.damaged_kind_other
}
