// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.Role
import org.jetbrains.compose.resources.pluralStringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_and_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_group_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_layout_many
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_layout_many_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_layout_one
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_layout_one_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_libraries_found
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
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.rememberExpandedSheetState
import snd.komelia.ui.common.looks.NameColourPicker
import snd.komelia.ui.common.looks.rememberNameColourState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_folder_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_folder_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_library_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_library_title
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_added_before
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_library_unknown
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_kept
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_marked_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add_and_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_add_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_change_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_cbr_only
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_cbr_skipped
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_cbr_skipped_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_found_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_is_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_never_changed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_none_found
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_not_a_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_overlaps
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.FolderMarkers.Marked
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
 *
 * fork: a folder can also be added as a folder of libraries (one per folder inside); the sheet offers both and
 * picks the one the folder's layout suggests. [onAdded] gets the new library, or null for a folder of libraries.
 */
private val logger = KotlinLogging.logger("snd.komelia.ui.settings.local.AddLocalLibraryFlow")

@Composable
fun AddLocalLibraryFlow(
    libraries: LocalLibraries,
    onAdded: (KomgaLibraryId?) -> Unit,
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
    onAdded: (KomgaLibraryId?) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // fork (6 Dec): what the folder's own file says it is (a download folder, a server's, a library's), if anything
    var marked by remember(folder) { mutableStateOf<Marked?>(null) }
    // whether that file has been looked for yet (the note for a folder new to the app waits for it)
    var markedRead by remember(folder) { mutableStateOf(false) }
    // fork (several servers, step 1): a flower name and colour offered, or a name of your own (the folder's to start);
    // fork (6 Dec): a downloaded server's or library's own name and colour, when its file says them
    val look = rememberNameColourState(currentName = presetName(marked), currentColour = presetColour(marked))
    var folderName by remember(folder) { mutableStateOf("") }
    var layout by remember(folder) { mutableStateOf<LocalLibraries.FolderLayout?>(null) }
    var asGroup by remember(folder) { mutableStateOf(false) }
    var refusal by remember(folder) { mutableStateOf<AddResult?>(null) }
    var adding by remember { mutableStateOf(false) }
    val place = remember(folder) { libraries.placeOf(folder) ?: "" }

    LaunchedEffect(folder) {
        folderName = libraries.suggestedName(folder) ?: ""
        marked = markedFolder(libraries, folder)
        markedRead = true
        if (marked == null) look.ownName = folderName
        layout = runCatching { libraries.inspect(folder) }.getOrNull()
            ?: LocalLibraries.FolderLayout(0, emptyList(), looksLikeFolderOfLibraries = false)
        asGroup = when (marked) {
            is Marked.Server, is Marked.Group -> true
            is Marked.Library -> false
            else -> layout?.looksLikeFolderOfLibraries == true
        }
    }
    val downloadFolder = marked as? Marked.Downloads
    val seriesFound = layout?.seriesAsOneLibrary
    // fork: CBR files a scan will skip; looked for after the layout, so the series count isn't held up by it
    var cbrLook by remember(folder) { mutableStateOf<LocalLibraries.CbrLook?>(null) }
    LaunchedEffect(folder) {
        cbrLook = try {
            libraries.lookForCbr(folder)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // the note is only a help: without it the sheet works as before
            logger.warn(e) { "Couldn't look for CBR files in the picked folder" }
            null
        }
    }
    val cbrOnly = cbrLook?.let { it.complete && !it.readable && it.cbr > 0 } == true

    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(onDismissRequest = onCancel, sheetState = sheetState) {
        Column(
            // fork: scrolls, so the buttons stay reachable on a phone on its side
            modifier = Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
            // fork: one library, or one per folder inside (only offered when there are folders inside)
            val inside = layout?.librariesInside.orEmpty()
            if (downloadFolder == null && (layout?.folders ?: 0) > 0) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LayoutChoice(
                        selected = !asGroup,
                        title = stringResource(Res.string.local_libraries_layout_one),
                        description = stringResource(Res.string.local_libraries_layout_one_desc),
                        onClick = { asGroup = false; refusal = null },
                    )
                    LayoutChoice(
                        selected = asGroup,
                        title = stringResource(Res.string.local_libraries_layout_many),
                        description = stringResource(Res.string.local_libraries_layout_many_desc),
                        onClick = { asGroup = true; refusal = null },
                    )
                }
            }
            if (downloadFolder == null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(
                        if (asGroup) Res.string.looks_name_folder_title else Res.string.looks_name_library_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(
                        if (asGroup) Res.string.looks_name_folder_desc else Res.string.looks_name_library_desc
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (downloadFolder == null) NameColourPicker(look)
            markedNote(marked)?.let { Note(Icons.Default.Info, it) }
            if (downloadFolder != null) {
                // the servers' own notes stand for the series count: each is a folder of libraries
            } else if (cbrOnly) {
                val count = cbrLook?.cbr ?: 0
                Note(Icons.Default.Warning, pluralStringResource(Res.plurals.local_libraries_cbr_only, count, count))
            } else if (asGroup) {
                val shown = inside.take(4).joinToString(", ")
                val names = if (inside.size > 4) {
                    stringResource(Res.string.local_libraries_and_more, shown, inside.size - 4)
                } else shown
                Note(
                    Icons.Default.CheckCircle,
                    pluralStringResource(Res.plurals.local_libraries_libraries_found, inside.size, inside.size, names) +
                        " " + stringResource(Res.string.local_libraries_group_desc, folderName),
                )
            } else seriesFound?.let { count ->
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
            cbrLook?.takeIf { !cbrOnly && it.cbr > 0 }?.let { look ->
                val text = if (look.complete) Res.plurals.local_libraries_cbr_skipped
                else Res.plurals.local_libraries_cbr_skipped_more
                Note(Icons.Default.Warning, pluralStringResource(text, look.cbr, look.cbr))
            }
            // fork (the user, 6 Dec): a folder new to the app is told what the app keeps in it; a download folder, or
            // one added before (its .komalilly file says so), already has it
            if (markedRead && marked == null) {
                Note(Icons.Default.Info, stringResource(Res.string.local_libraries_never_changed))
            }
            refusal?.let { Note(Icons.Default.Warning, refusalText(it), error = true) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.dialog_cancel)) }
                Button(
                    enabled = !adding && layout != null && (downloadFolder != null || look.isValid),
                    onClick = {
                        adding = true
                        scope.launch {
                            val result = when {
                                downloadFolder != null -> libraries.addDownloads(folder, downloadFolder.servers)
                                asGroup -> libraries.addGroup(folder)
                                else -> libraries.add(folder, look.name)
                            }
                            when (result) {
                                is AddResult.Added -> {
                                    libraries.setLook(result.libraryId, look.name, look.colour)
                                    onAdded(result.libraryId)
                                }

                                is AddResult.GroupAdded -> {
                                    libraries.setGroupLook(result.groupId, look.name, look.colour)
                                    onAdded(null)
                                }

                                is AddResult.DownloadsAdded -> onAdded(null)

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

/**
 * fork (6 Dec): what the picked folder's file says, read once; a download folder with no server's folder in it is
 * taken for an ordinary folder (there's nothing of it to add as servers).
 */
private suspend fun markedFolder(libraries: LocalLibraries, folder: PlatformFile): Marked? {
    val marked = try {
        libraries.marked(folder)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // the sheet works as for any folder without it
        logger.warn(e) { "Couldn't read what the picked folder is" }
        null
    }
    return marked.takeUnless { it is Marked.Downloads && it.servers.isEmpty() }
}

private fun presetName(marked: Marked?): String? = when (marked) {
    is Marked.Server -> marked.folder.name
    is Marked.Library -> marked.name
    is Marked.Group -> marked.name
    else -> null
}

private fun presetColour(marked: Marked?): Long? = when (marked) {
    is Marked.Server -> marked.folder.colour
    is Marked.Library -> marked.colour ?: marked.serverColour
    is Marked.Group -> marked.colour
    else -> null
}

/** fork (6 Dec): what the sheet says about a folder its file describes. */
@Composable
private fun markedNote(marked: Marked?): String? = when (marked) {
    is Marked.Downloads -> {
        val names = marked.servers.joinToString(", ") { it.name }
        val count = marked.servers.size
        pluralStringResource(Res.plurals.local_libraries_marked_downloads, count, count, names)
    }

    is Marked.Server -> stringResource(
        if (marked.folder.kept) Res.string.local_libraries_marked_kept else Res.string.local_libraries_marked_server,
        marked.folder.name,
    )

    is Marked.Library -> {
        val server = marked.serverName
        when {
            server != null -> stringResource(Res.string.local_libraries_marked_library, server)
            marked.downloaded -> stringResource(Res.string.local_libraries_marked_library_unknown)
            else -> stringResource(Res.string.local_libraries_marked_added_before)
        }
    }

    is Marked.Group -> stringResource(Res.string.local_libraries_marked_added_before)

    null -> null
}

@Composable
fun refusalText(result: AddResult): String = when (result) {
    is AddResult.Overlaps -> stringResource(Res.string.local_libraries_overlaps, result.libraryName)
    AddResult.Downloads -> stringResource(Res.string.local_libraries_is_downloads)
    AddResult.NotAFolder, is AddResult.Added, is AddResult.GroupAdded, is AddResult.DownloadsAdded ->
        stringResource(Res.string.local_libraries_not_a_folder)
}

/** fork: one of the two ways to add a folder, as a radio row in an outlined box. */
@Composable
private fun LayoutChoice(selected: Boolean, title: String, description: String, onClick: () -> Unit) {
    Surface(
        shape = cornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        ) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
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
