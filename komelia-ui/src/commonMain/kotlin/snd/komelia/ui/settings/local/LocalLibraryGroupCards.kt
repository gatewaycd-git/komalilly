// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import snd.komelia.ui.common.components.CARD_ROW
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_count
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_library_in_app_storage
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_run_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_show_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_choose_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_counts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_book_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_group_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_group_empty
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_group_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_member_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_group_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_group_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rename_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rescan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning_start
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_unreachable
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LookBadge
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.NameColourDialog
import snd.komelia.ui.common.looks.TakenLook
import snd.komelia.ui.common.looks.lookColour
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_and_colour
import snd.komga.client.library.KomgaLibraryId

/**
 * The folders of libraries in Settings › Accounts & libraries, laid out like the Komga card: the folder at the top,
 * a line per library with its on/off switch, then Rescan and Remove for the whole folder. Libraries come and go
 * with the folders inside it, so a single one is switched off rather than removed.
 */
@Composable
internal fun LocalLibraryGroupCards(
    vm: LocalLibrariesViewModel,
    columns: Int,
    hidden: Set<KomgaLibraryId>,
    onShownChange: ((KomgaLibraryId, Boolean) -> Unit)?,
    onRename: (LocalLibraries.Overview) -> Unit,
    onFindDetails: ((LocalLibraries.Overview) -> Unit)?,
    tag: @Composable () -> Unit,
) {
    val groups = vm.groups.collectAsState().value
    val scans = vm.scans.collectAsState().value
    val groupScans = vm.groupScans.collectAsState().value
    val problem = vm.relocateGroupProblem.collectAsState().value
    var removing by remember { mutableStateOf<LocalLibraries.GroupOverview?>(null) }
    var relocating by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<LocalLibraries.GroupOverview?>(null) }

    groups.forEach { group ->
        GroupCard(
            group = group,
            columns = columns,
            scans = scans,
            scanning = group.id in groupScans,
            problem = problem?.takeIf { it.first == group.id }?.second,
            hidden = hidden,
            onShownChange = onShownChange,
            onRename = onRename,
            onFindDetails = onFindDetails,
            onRescan = { vm.rescanGroup(group.id) },
            onRemove = { removing = group },
            onChooseAgain = { relocating = group.id },
            onNameAndColour = { naming = group },
            tag = tag,
        )
    }

    naming?.let { group ->
        NameColourDialog(
            shownName = group.name,
            currentName = group.name.takeIf { group.named },
            currentColour = group.colour,
            colourKey = group.id,
            ownNameSuggestion = group.name,
            taken = groups.filter { it.id != group.id }
                .map { other -> TakenLook(other.name.takeIf { other.named }, other.colour, other.id) },
            onSave = { name, colour -> vm.setGroupLook(group.id, name, colour); naming = null },
            onDismiss = { naming = null },
        )
    }

    removing?.let { group ->
        ConfirmationDialog(
            title = stringResource(Res.string.local_libraries_remove_group_title, group.name),
            body = stringResource(Res.string.local_libraries_remove_group_body),
            buttonConfirm = stringResource(Res.string.local_libraries_remove),
            onDialogConfirm = { vm.removeGroup(group.id) },
            onDialogDismiss = { removing = null },
        )
    }
    relocating?.let { id ->
        StoragePermissionRequestDialog(startInDocuments = false) { folder ->
            relocating = null
            folder?.let { vm.relocateGroup(id, it) }
        }
    }
}

@Composable
private fun GroupCard(
    group: LocalLibraries.GroupOverview,
    columns: Int,
    scans: Map<KomgaLibraryId, LocalLibraries.ScanProgress>,
    scanning: Boolean,
    problem: LocalLibraries.AddResult?,
    hidden: Set<KomgaLibraryId>,
    onShownChange: ((KomgaLibraryId, Boolean) -> Unit)?,
    onRename: (LocalLibraries.Overview) -> Unit,
    onFindDetails: ((LocalLibraries.Overview) -> Unit)?,
    onRescan: () -> Unit,
    onRemove: () -> Unit,
    onChooseAgain: () -> Unit,
    onNameAndColour: () -> Unit,
    tag: @Composable () -> Unit,
) {
    val unreachable = group.status == LocalLibraryStatus.UNREACHABLE
    // fork (several servers, step 1): the folder's colour marks the card and its libraries
    val colour = lookColour(group.colour, group.id)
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
            CardHead({ LookBadge(colour, LibrarySource.Kind.FOLDER.icon) }, tag) {
                Text(group.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    pluralStringResource(
                        Res.plurals.local_libraries_group_count,
                        group.libraries.size,
                        group.libraries.size,
                    ) + " · " + group.place,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // fork (the user, 6 Dec): a removed server's kept downloads, still in the app's own storage
            if (group.goesWithTheApp) Text(
                stringResource(Res.string.local_library_in_app_storage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (unreachable) {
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
            }

            if (group.libraries.isEmpty()) {
                if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                else Text(
                    stringResource(Res.string.local_libraries_group_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    group.libraries.chunked(columns).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            row.forEach { library ->
                                MemberLine(
                                    library = library,
                                    colour = colour,
                                    // when the whole folder is gone the card says so once, above the lines
                                    groupUnreachable = unreachable,
                                    scan = scans[library.libraryId],
                                    shown = library.libraryId !in hidden,
                                    onShownChange = onShownChange?.let { change ->
                                        { shown: Boolean -> change(library.libraryId, shown) }
                                    },
                                    onRename = { onRename(library) },
                                    onFindDetails = onFindDetails?.let { find -> { find(library) } },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Text(
                    stringResource(Res.string.local_libraries_group_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SteadyRow(
                items = listOf(
                    SteadyItem {
                        OutlinedButton(onClick = onNameAndColour) {
                            ChipText(stringResource(Res.string.looks_name_and_colour))
                        }
                    },
                    SteadyItem {
                        if (unreachable) {
                            Button(onClick = onChooseAgain) {
                                ChipText(stringResource(Res.string.local_libraries_choose_again))
                            }
                        } else {
                            OutlinedButton(onClick = onRescan, enabled = !scanning) {
                                ChipText(stringResource(Res.string.local_libraries_rescan))
                            }
                        }
                    },
                    SteadyItem {
                        OutlinedButton(onClick = onRemove) {
                            ChipText(
                                stringResource(Res.string.local_libraries_remove),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                ),
                gap = 8.dp,
                splitBelow = CARD_ROW,
            )
        }
    }
}

/** One library of a folder of libraries: switch, name, counts or scan progress, and a rename button. */
@Composable
private fun MemberLine(
    library: LocalLibraries.Overview,
    colour: androidx.compose.ui.graphics.Color,
    groupUnreachable: Boolean,
    scan: LocalLibraries.ScanProgress?,
    shown: Boolean,
    onShownChange: ((Boolean) -> Unit)?,
    onRename: () -> Unit,
    onFindDetails: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.padding(vertical = 6.dp),
    ) {
        if (onShownChange != null) {
            val showLabel = stringResource(Res.string.accounts_show_library, library.name)
            Switch(
                checked = shown,
                onCheckedChange = onShownChange,
                modifier = Modifier.semantics { contentDescription = showLabel },
            )
        }
        // fork (several servers, step 1): a ring in the folder's colour (grey when switched off)
        LookDot(if (shown) colour else MaterialTheme.colorScheme.outlineVariant, ring = true)
        Column(Modifier.weight(1f)) {
            Text(
                library.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (shown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val unreachable = library.status == LocalLibraryStatus.UNREACHABLE && scan == null && !groupUnreachable
            Text(
                when {
                    unreachable -> stringResource(Res.string.local_libraries_member_unreachable)
                    scan != null && scan.total > 0 ->
                        pluralStringResource(Res.plurals.local_libraries_scanning, scan.total, scan.done, scan.total)
                    scan != null || library.status == LocalLibraryStatus.SCANNING ->
                        stringResource(Res.string.local_libraries_scanning_start)
                    else -> stringResource(
                        Res.string.local_libraries_counts,
                        pluralStringResource(Res.plurals.series_count, library.series, library.series),
                        pluralStringResource(Res.plurals.local_libraries_book_count, library.books, library.books),
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (unreachable) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val renameLabel = stringResource(Res.string.local_libraries_rename_library, library.name)
        IconButton(onClick = onRename, modifier = Modifier.semantics { contentDescription = renameLabel }) {
            Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // fork: Find details for this library (step 8)
        if (onFindDetails != null) {
            val findLabel = stringResource(Res.string.find_details_run_title, library.name)
            IconButton(onClick = onFindDetails, modifier = Modifier.semantics { contentDescription = findLabel }) {
                Icon(Icons.Default.ManageSearch, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
