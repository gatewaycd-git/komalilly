// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add_and_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_change_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_found_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_is_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_never_changed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_none_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_not_a_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_overlaps
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.library.KomgaLibraryId

/**
 * Adding a local library: the system folder picker (anywhere, not only Documents), then a sheet with the folder,
 * its name (the folder's own, editable), how many series folders it has, and what the app will and won't do with
 * it. Used by Settings, the welcome and sign-in screens, and the library menu.
 */
@Composable
fun AddLocalLibraryFlow(
    libraries: LocalLibraries,
    onAdded: (KomgaLibraryId) -> Unit,
    onCancel: () -> Unit,
) {
    var folder by remember { mutableStateOf<PlatformFile?>(null) }
    var picking by remember { mutableStateOf(true) }

    if (picking) {
        StoragePermissionRequestDialog(startInDocuments = false) { picked ->
            picking = false
            if (picked == null && folder == null) onCancel() else if (picked != null) folder = picked
        }
    }
    folder?.let { picked ->
        AddLocalLibrarySheet(
            libraries = libraries,
            folder = picked,
            onChangeFolder = { picking = true },
            onAdded = onAdded,
            onCancel = onCancel,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddLocalLibrarySheet(
    libraries: LocalLibraries,
    folder: PlatformFile,
    onChangeFolder: () -> Unit,
    onAdded: (KomgaLibraryId) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember(folder) { mutableStateOf("") }
    var folderName by remember(folder) { mutableStateOf("") }
    var seriesFound by remember(folder) { mutableStateOf<Int?>(null) }
    var refusal by remember(folder) { mutableStateOf<AddResult?>(null) }
    var adding by remember { mutableStateOf(false) }
    val place = remember(folder) { libraries.placeOf(folder) ?: "" }

    LaunchedEffect(folder) {
        folderName = libraries.suggestedName(folder) ?: ""
        name = folderName
        seriesFound = runCatching { libraries.countSeriesFolders(folder) }.getOrDefault(0)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onCancel, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp).padding(bottom = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(Res.string.local_libraries_add_title), style = MaterialTheme.typography.headlineSmall)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer, cornerShape(16.dp))
                    .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            ) {
                Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(folderName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        place,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onChangeFolder) { Text(stringResource(Res.string.local_libraries_change_folder)) }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.local_libraries_name)) },
                singleLine = true,
                shape = cornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            seriesFound?.let { count ->
                if (count > 0) {
                    Note(
                        Icons.Default.CheckCircle,
                        stringResource(Res.string.local_libraries_found, count) + " " +
                            stringResource(Res.string.local_libraries_found_desc, folderName),
                    )
                } else {
                    Note(Icons.Default.Warning, stringResource(Res.string.local_libraries_none_found))
                }
            }
            Note(Icons.Default.Info, stringResource(Res.string.local_libraries_never_changed))
            refusal?.let { Note(Icons.Default.Warning, refusalText(it), error = true) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.dialog_cancel)) }
                Button(
                    enabled = !adding && name.isNotBlank(),
                    onClick = {
                        adding = true
                        scope.launch {
                            when (val result = libraries.add(folder, name)) {
                                is AddResult.Added -> onAdded(result.libraryId)
                                else -> refusal = result
                            }
                            adding = false
                        }
                    },
                ) { Text(stringResource(Res.string.local_libraries_add_and_scan)) }
            }
        }
    }
}

@Composable
fun refusalText(result: AddResult): String = when (result) {
    is AddResult.Overlaps -> stringResource(Res.string.local_libraries_overlaps, result.libraryName)
    AddResult.Downloads -> stringResource(Res.string.local_libraries_is_downloads)
    AddResult.NotAFolder, is AddResult.Added -> stringResource(Res.string.local_libraries_not_a_folder)
}

@Composable
private fun Note(icon: ImageVector, text: String, error: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            icon,
            null,
            modifier = Modifier.size(18.dp).padding(top = 1.dp),
            tint = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
