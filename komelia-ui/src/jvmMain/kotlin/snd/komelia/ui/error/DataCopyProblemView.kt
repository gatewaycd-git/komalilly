// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.Theme
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.TextButton

/** Shown instead of the app when the data of earlier versions couldn't be copied to the app's own folder. */
@Composable
fun DataCopyProblemView(
    problem: DataCopyProblem,
    oldFolder: String,
    newFolder: String,
    technicalDetails: String,
    onTryAgain: () -> Unit,
    onStartWithout: () -> Unit,
    onExit: () -> Unit,
) {
    val words = when (problem) {
        DataCopyProblem.NO_SPACE -> stringResource(Res.string.data_copy_no_space, newFolder)
        DataCopyProblem.IN_USE -> stringResource(Res.string.data_copy_in_use)
        DataCopyProblem.DAMAGED -> stringResource(Res.string.data_copy_damaged, oldFolder)
        DataCopyProblem.NO_ACCESS -> stringResource(Res.string.data_copy_no_access, oldFolder, newFolder)
        DataCopyProblem.OTHER -> stringResource(Res.string.data_copy_other)
    }
    var showDetails by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = Theme.DARK.colorScheme) {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.padding(24.dp).widthIn(max = 720.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(stringResource(Res.string.data_copy_title), style = MaterialTheme.typography.headlineSmall)
                Text(words)
                Text(stringResource(Res.string.data_copy_kept, oldFolder))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onTryAgain) { Text(stringResource(Res.string.data_copy_try_again)) }
                    OutlinedButton(onClick = onStartWithout) {
                        Text(stringResource(Res.string.data_copy_start_without))
                    }
                    TextButton(onClick = onExit) { Text(stringResource(Res.string.data_copy_exit)) }
                }
                Text(
                    stringResource(Res.string.data_copy_start_without_note),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(stringResource(Res.string.error_page_details))
                }
                if (showDetails) SelectionContainer {
                    Text(
                        technicalDetails.replace("\t", "    "),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp),
                    )
                }
            }
        }
    }
}
