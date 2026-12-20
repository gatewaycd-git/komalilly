// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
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
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_choose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_not_that_one
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_not_that_one_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.folder_again_ok
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalLibraries.ChosenAgain
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komelia.ui.error.plainError
import snd.komelia.ui.heartbeat.ServerMark

private val logger = KotlinLogging.logger("snd.komelia.ui.common.components.ChooseFolderAgain")

/** Chooses a folder again for [mark]'s id: what came of it. */
typealias ChooseFolderAgain = suspend (id: String, folder: PlatformFile) -> ChosenAgain

private sealed interface Step {
    data object Picking : Step
    data object Working : Step
    data class NotThatOne(val expected: String) : Step
    data object Gone : Step
    data class Failed(val error: Throwable) : Step
}

/**
 * fork (19 Dec, item 7 of the integration-test review): the system's leave to read [mark]'s folder is gone (after a
 * restore onto a new phone, say): its picker opens at that folder, and choosing it gives the leave back. Another
 * folder is said to be another, with where the right one is, and it can be chosen again; nothing changes until it is
 * the same one. [onDone]: closed, whatever came of it.
 */
@Composable
fun ChooseFolderAgainFlow(mark: ServerMark, chooseAgain: ChooseFolderAgain, onDone: () -> Unit) {
    var step by remember(mark.url) { mutableStateOf<Step>(Step.Picking) }
    val scope = rememberCoroutineScope()
    when (val now = step) {
        Step.Picking -> StoragePermissionRequestDialog(startInDocuments = false, startAt = mark.folderKey) { folder ->
            if (folder == null) onDone()
            else {
                step = Step.Working
                scope.launch {
                    val result = try {
                        chooseAgain(mark.folderId, folder)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logger.warn(e) { "Couldn't take the folder chosen again for ${mark.name}" }
                        step = Step.Failed(e)
                        return@launch
                    }
                    when (result) {
                        ChosenAgain.Restored -> onDone()
                        ChosenAgain.Gone -> step = Step.Gone
                        is ChosenAgain.NotThatFolder -> step = Step.NotThatOne(result.expected)
                    }
                }
            }
        }

        Step.Working -> Unit
        is Step.NotThatOne -> Said(
            title = stringResource(Res.string.folder_again_not_that_one_title),
            text = stringResource(Res.string.folder_again_not_that_one, mark.name, now.expected),
            onClose = onDone,
            onChooseAgain = { step = Step.Picking },
        )

        Step.Gone -> Said(title = null, text = stringResource(Res.string.folder_again_gone), onClose = onDone)
        is Step.Failed -> Said(
            title = null,
            text = stringResource(Res.string.folder_again_failed, plainError(now.error)),
            onClose = onDone,
            onChooseAgain = { step = Step.Picking },
        )
    }
}

@Composable
private fun Said(title: String?, text: String, onClose: () -> Unit, onChooseAgain: (() -> Unit)? = null) {
    AppDialog(
        onDismissRequest = onClose,
        modifier = Modifier.widthIn(max = 520.dp),
        header = title?.let {
            {
                Text(
                    it,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
                )
            }
        },
        content = { Text(text, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) },
        controlButtons = {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (onChooseAgain == null) {
                    TextButton(onClick = onClose) { Text(stringResource(Res.string.folder_again_ok)) }
                } else {
                    TextButton(onClick = onClose) { Text(stringResource(Res.string.dialog_cancel)) }
                    FilledTonalButton(onClick = onChooseAgain) { Text(stringResource(Res.string.folder_again_choose)) }
                }
            }
        },
    )
}
