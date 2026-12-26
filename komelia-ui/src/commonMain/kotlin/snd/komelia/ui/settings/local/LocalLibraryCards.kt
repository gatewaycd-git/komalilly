// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.local

import snd.komelia.ui.common.components.CARD_ROW
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.ChipText
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.time_just_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.time_minutes_ago
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.time_hours_ago
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.time_days_ago
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.accounts_show_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_library_in_app_storage
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_hidden_note
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_library_came_from
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_run_local_button
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_choose_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_counts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_book_count
import org.jetbrains.compose.resources.pluralStringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_name
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_never_scanned
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_remove_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rename_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_rescan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanned
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_scanning_start
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_unreachable
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton
import snd.komelia.ui.common.components.dashedBorder
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.StoragePermissionRequestDialog
import snd.komelia.ui.theme.cornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Color
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.looks.LookDot
import snd.komelia.ui.common.looks.LookBadge
import snd.komelia.ui.common.looks.NameColourDialog
import snd.komelia.ui.common.looks.TakenLook
import snd.komelia.ui.common.looks.lookColour
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_name_and_colour
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The local library cards of Settings › Accounts & libraries, with their rescan / rename / remove / choose-again
 * dialogs. [tag] is drawn in each card's top right corner (the "This device" mark).
 */
@Composable
internal fun LocalLibraryCards(
    vm: LocalLibrariesViewModel,
    columns: Int = 1,
    /** fork: local libraries switched off (hidden in the app, like a Komga library); with [onShownChange] */
    hidden: Set<KomgaLibraryId> = emptySet(),
    onShownChange: ((KomgaLibraryId, Boolean) -> Unit)? = null,
    tag: @Composable () -> Unit,
) {
    val rows = vm.rows.collectAsState().value
    val scans = vm.scans.collectAsState().value
    val relocateProblem = vm.relocateProblem.collectAsState().value
    var renaming by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    // fork (several servers, step 1): a library added on its own is named and coloured like a server
    var naming by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    var removing by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    // fork: Find details for the whole library (step 8), when Find details is on
    var findingDetails by remember { mutableStateOf<LocalLibraries.Overview?>(null) }
    val onFindDetails: ((LocalLibraries.Overview) -> Unit)? =
        if (snd.komelia.ui.LocalFindDetailsAvailable.current) { library -> findingDetails = library } else null
    var relocating by remember { mutableStateOf<KomgaLibraryId?>(null) }

    // fork: folders of libraries, one card each with their libraries inside
    LocalLibraryGroupCards(
        vm = vm,
        columns = columns,
        hidden = hidden,
        onShownChange = onShownChange,
        onRename = { renaming = it },
        onFindDetails = onFindDetails,
        tag = tag,
    )

    // several to a row on wide screens. Each its own height: sharing the row's, buttons that wrapped onto a second line
    // were cut off (Remove, with Find details on)
    rows.orEmpty().filter { it.groupId == null }.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { library ->
                LibraryCard(
                    library = library,
                    scan = scans[library.libraryId],
                    problem = relocateProblem?.takeIf { it.first == library.libraryId }?.second,
                    tag = tag,
                    shown = library.libraryId !in hidden,
                    onShownChange = onShownChange?.let { change -> { shown -> change(library.libraryId, shown) } },
                    onRescan = { vm.rescan(library.libraryId) },
                    onRename = { naming = library },
                    onRemove = { removing = library },
                    onChooseAgain = { relocating = library.libraryId },
                    onFindDetails = onFindDetails?.let { find -> { find(library) } },
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    findingDetails?.let { library ->
        snd.komelia.ui.settings.finddetails.FindDetailsRunDialog(library.libraryId, library.name) {
            findingDetails = null
        }
    }
    naming?.let { library ->
        NameColourDialog(
            shownName = library.name,
            currentName = library.name,
            currentColour = library.colour,
            colourKey = library.libraryId.value,
            taken = rows.orEmpty().filter { it.libraryId != library.libraryId }
                .map { TakenLook(it.name, it.colour, it.libraryId.value) },
            onSave = { name, colour -> vm.setLook(library.libraryId, name, colour); naming = null },
            onDismiss = { naming = null },
        )
    }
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

/**
 * The top of a library's or folder's card: [badge], [text] and [tag] beside each other. The tag goes below on a narrow
 * card (Settings beside its list on a phone on its side): it left the text a few letters a line.
 */
@Composable
internal fun CardHead(
    badge: @Composable () -> Unit,
    tag: @Composable () -> Unit,
    text: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints {
        val isNarrow = maxWidth < 300.dp
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                badge()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = text)
                if (!isNarrow) tag()
            }
            if (isNarrow) tag()
        }
    }
}

@Composable
private fun LibraryCard(
    library: LocalLibraries.Overview,
    scan: LocalLibraries.ScanProgress?,
    problem: LocalLibraries.AddResult?,
    tag: @Composable () -> Unit,
    shown: Boolean,
    onShownChange: ((Boolean) -> Unit)?,
    onRescan: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onChooseAgain: () -> Unit,
    onFindDetails: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val unreachable = library.status == LocalLibraryStatus.UNREACHABLE
    val colour = lookColour(library.colour, library.libraryId.value)
    Surface(
        shape = cornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (unreachable) MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // fork (several servers, step 1): its own colour
            CardHead({ LookBadge(colour, LibrarySource.Kind.LOCAL_LIBRARY.icon) }, tag) {
                Text(library.name, style = MaterialTheme.typography.titleMedium)
                // fork (6 Dec): a downloaded library added on its own says which server it came from
                library.cameFrom?.let { server ->
                    Text(
                        stringResource(Res.string.local_library_came_from, server),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    library.place,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // fork (the user, 6 Dec): a removed server's kept downloads, still in the app's own storage
            if (library.goesWithTheApp) Text(
                stringResource(Res.string.local_library_in_app_storage),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // fork: the icon heads the card and the library is a line under it, as on a server's or folder's card
            if (onShownChange != null) ShownLine(library.name, colour, shown, onShownChange)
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
                        OutlinedButton(onClick = onRemove) {
                            // fork: red like the folder card's Remove and the Komga card's Sign out
                            Text(
                                stringResource(Res.string.local_libraries_remove),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                scan != null || library.status == LocalLibraryStatus.SCANNING -> {
                    Text(
                        if (scan == null || scan.total == 0) stringResource(Res.string.local_libraries_scanning_start)
                        else pluralStringResource(
                            Res.plurals.local_libraries_scanning, scan.total, scan.done, scan.total,
                        ),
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
                    if (!shown) Text(
                        stringResource(Res.string.local_libraries_hidden_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val counts = stringResource(
                        Res.string.local_libraries_counts,
                        pluralStringResource(Res.plurals.series_count, library.series, library.series),
                        pluralStringResource(Res.plurals.local_libraries_book_count, library.books, library.books),
                    )
                    Text(
                        library.lastScan?.let { stringResource(Res.string.local_libraries_scanned, counts, ago(it)) }
                            ?: stringResource(Res.string.local_libraries_never_scanned, counts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val rescan = stringResource(Res.string.local_libraries_rescan)
                    val nameAndColour = stringResource(Res.string.looks_name_and_colour)
                    val findDetails = stringResource(Res.string.find_details_run_local_button)
                    val remove = stringResource(Res.string.local_libraries_remove)
                    SteadyRow(
                        items = listOfNotNull(
                            SteadyItem { OutlinedButton(onClick = onRescan) { ChipText(rescan) } },
                            SteadyItem { OutlinedButton(onClick = onRename) { ChipText(nameAndColour) } },
                            onFindDetails?.let { find ->
                                SteadyItem { OutlinedButton(onClick = find) { ChipText(findDetails) } }
                            },
                            // fork: red like the folder card's Remove and the Komga card's Sign out
                            SteadyItem {
                                OutlinedButton(onClick = onRemove) {
                                    ChipText(remove, color = MaterialTheme.colorScheme.error)
                                }
                            },
                        ),
                        gap = 8.dp,
                        splitBelow = CARD_ROW,
                    )
                }
            }
        }
    }
}

/** On / off like a Komga library's switch: off hides it everywhere in the app, nothing is removed. */
@Composable
private fun ShownLine(name: String, colour: Color, shown: Boolean, onShownChange: (Boolean) -> Unit) {
    val showLabel = stringResource(Res.string.accounts_show_library, name)
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.heightIn(min = 60.dp),
        ) {
            Switch(
                checked = shown,
                onCheckedChange = onShownChange,
                modifier = Modifier.semantics { contentDescription = showLabel },
            )
            LookDot(if (shown) colour else MaterialTheme.colorScheme.outlineVariant, ring = false)
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (shown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The dashed full-width "+ Add" button. */
@Composable
internal fun AddButton(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .dashedBorder(1.dp, MaterialTheme.colorScheme.primary, cornerShape(20.dp), on = 6.dp, off = 4.dp)
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, color = MaterialTheme.colorScheme.primary)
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
@Composable
private fun ago(time: Instant): String {
    val since = Clock.System.now() - time
    val (text, count) = when {
        since < 1.minutes -> return stringResource(Res.string.time_just_now)
        since < 1.hours -> Res.plurals.time_minutes_ago to since.inWholeMinutes.toInt()
        since < 1.days -> Res.plurals.time_hours_ago to since.inWholeHours.toInt()
        else -> Res.plurals.time_days_ago to since.inWholeDays.toInt()
    }
    return pluralStringResource(text, count, count)
}
