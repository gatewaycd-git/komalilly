// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_choose_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_counts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_footer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_never_scanned
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rename
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rename_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rescan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanned
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning_start
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_unreachable
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.dashedBorder
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Clock
import kotlin.time.Instant

/** Settings › Local libraries: folders on this device used as libraries. */
class LocalLibrariesScreen : Screen {
    @Composable
    override fun Content() {
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel { viewModelFactory.getLocalLibrariesViewModel() }
        LocalLibrariesContent(vm)
    }
}

@Composable
private fun LocalLibrariesContent(vm: LocalLibrariesViewModel) {
    val rows = vm.rows.collectAsState().value
    val scans = vm.scans.collectAsState().value
    val relocateProblem = vm.relocateProblem.collectAsState().value
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    var removing by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    var relocating by remember { mutableStateOf<KomgaLibraryId?>(null) }

    SettingsScreenContainer(stringResource(Res.string.local_libraries_title)) {
        Text(
            stringResource(Res.string.local_libraries_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        rows.orEmpty().forEach { library ->
            LibraryCard(
                library = library,
                scan = scans[library.libraryId],
                problem = relocateProblem?.takeIf { it.first == library.libraryId }?.second,
                onRescan = { vm.rescan(library.libraryId) },
                onRename = { renaming = library },
                onRemove = { removing = library },
                onChooseAgain = { relocating = library.libraryId },
            )
            Spacer(Modifier.height(12.dp))
        }
        AddButton(onClick = { adding = true })
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(Res.string.local_libraries_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    if (adding) AddLocalLibraryFlow(vm.libraries, onAdded = { adding = false }, onCancel = { adding = false })
    renaming?.let { library ->
        RenameDialog(library.name, onRename = { vm.rename(library.libraryId, it); renaming = null }) { renaming = null }
    }
    removing?.let { library ->
        ConfirmationDialog(
            title = stringResource(Res.string.local_libraries_remove_title, library.name),
            body = stringResource(Res.string.local_libraries_remove_body),
            buttonConfirm = stringResource(Res.string.local_libraries_remove),
            onDialogConfirm = { vm.remove(library.libraryId) },
            onDialogDismiss = { removing = null },
        )
    }
    relocating?.let { id ->
        StoragePermissionRequestDialog(startInDocuments = false) { folder ->
            relocating = null
            folder?.let { vm.relocate(id, it) }
        }
    }
}

@Composable
private fun LibraryCard(
    library: LocalLibraries.Overview,
    scan: LocalLibraries.ScanProgress?,
    problem: LocalLibraries.AddResult?,
    onRescan: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onChooseAgain: () -> Unit,
) {
    val unreachable = library.status == LocalLibraryStatus.UNREACHABLE
    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (unreachable) MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(library.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    library.place,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                unreachable -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.Warning,
                            null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            stringResource(Res.string.local_libraries_unreachable),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    problem?.let {
                        Text(
                            refusalText(it),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onChooseAgain) {
                            Text(stringResource(Res.string.local_libraries_choose_again))
                        }
                        OutlinedButton(onClick = onRemove) { Text(stringResource(Res.string.local_libraries_remove)) }
                    }
                }

                scan != null || library.status == LocalLibraryStatus.SCANNING -> {
                    Text(
                        if (scan == null || scan.total == 0) stringResource(Res.string.local_libraries_scanning_start)
                        else stringResource(Res.string.local_libraries_scanning, scan.done, scan.total),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (scan != null && scan.total > 0) {
                        LinearProgressIndicator(
                            progress = { scan.done.toFloat() / scan.total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                else -> {
                    val counts = stringResource(Res.string.local_libraries_counts, library.series, library.books)
                    Text(
                        library.lastScan?.let { stringResource(Res.string.local_libraries_scanned, counts, ago(it)) }
                            ?: stringResource(Res.string.local_libraries_never_scanned, counts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRescan) { Text(stringResource(Res.string.local_libraries_rescan)) }
                        OutlinedButton(onClick = onRename) { Text(stringResource(Res.string.local_libraries_rename)) }
                        OutlinedButton(onClick = onRemove) { Text(stringResource(Res.string.local_libraries_remove)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .dashedBorder(1.dp, MaterialTheme.colorScheme.primary, cornerShape(20.dp), on = 6.dp, off = 4.dp)
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(Res.string.local_libraries_add), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun RenameDialog(current: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.local_libraries_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.local_libraries_name)) },
                singleLine = true,
                shape = cornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(enabled = name.isNotBlank(), onClick = { onRename(name) }) {
                Text(stringResource(Res.string.dialog_confirm))
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text(stringResource(Res.string.dialog_cancel)) } },
    )
}

/** "5 minutes ago", "3 hours ago", "2 days ago". */
private fun ago(time: Instant): String {
    val minutes = (Clock.System.now() - time).inWholeMinutes
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes minute${if (minutes == 1L) "" else "s"} ago"
        minutes < 60 * 24 -> "${minutes / 60} hour${if (minutes / 60 == 1L) "" else "s"} ago"
        else -> "${minutes / (60 * 24)} day${if (minutes / (60 * 24) == 1L) "" else "s"} ago"
    }
}
