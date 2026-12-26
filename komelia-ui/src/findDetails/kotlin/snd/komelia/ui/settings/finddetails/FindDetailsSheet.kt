// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_book_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_reason_too_few
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_issue_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_volume_count
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import coil3.compose.AsyncImage
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.finder.Confidence
import snd.komelia.finder.FinderSource
import snd.komelia.finder.Match
import snd.komelia.finder.MatchReason
import snd.komelia.finder.SourceProblem
import snd.komelia.finder.SourceResult
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.offline.local.DetailsUndoCopy
import snd.komelia.offline.local.UndoCheck
import kotlin.time.Instant
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.theme.cornerShape

/**
 * "Find details…" from a series' menu. Not set up: what it does, a switch to turn it on, and the way to Settings.
 * Set up: the search (already run with the series' name), the results with covers, reasons and a link back to
 * each source, and after choosing one the comparison, field by field.
 */
@Composable
fun FindDetailsSheet(series: KomeliaSeries, onDismiss: () -> Unit) {
    val factory = LocalViewModelFactory.current.findDetailsModels
    val scope = rememberCoroutineScope()
    val vm = remember(series.id) { factory.getFindDetailsSheetViewModel(series, scope) }
    DisposableEffect(vm) { onDispose { vm.closed() } }
    val enabled by vm.enabled.collectAsState()
    if (!enabled) {
        NotSetUpDialog(isOn = vm.isOn.collectAsState().value, onTurnOn = vm::turnOn, onDismiss = onDismiss)
        return
    }
    LaunchedEffect(Unit) { if (vm.results.value is FindDetailsSheetViewModel.Results.Idle) vm.search() }
    val compare by vm.compare.collectAsState()
    val saving by vm.saving.collectAsState()
    val saveBlock by vm.saveBlock.collectAsState()
    val canSave = saveBlock == null
    val undoing by vm.undoing.collectAsState()
    (undoing as? FindDetailsSheetViewModel.Undoing.Asking)?.let { asking ->
        UndoAskDialog(asking.check, onUndo = { vm.undo(force = true) }, onCancel = vm::cancelUndo)
    }
    (undoing as? FindDetailsSheetViewModel.Undoing.AskingRestore)?.let { asking ->
        RestoreAskDialog(asking.original, onRestore = vm::restore, onCancel = vm::cancelUndo)
    }
    val undoCopy by vm.undoCopy.collectAsState()
    val originalCopy by vm.originalCopy.collectAsState()
    val canRestore = vm.canRestore(undoCopy, originalCopy)
    // the books of a series matched on a source that knows them (ComicVine): a Books tab beside the series
    val bookMatch = (compare as? FindDetailsSheetViewModel.Compare.Ready)?.match?.series
        ?.takeIf { vm.knowsBooks(it.source) }
    val booksVm = remember(bookMatch?.id) {
        bookMatch?.let { factory.getFindDetailsBooksViewModel(series.id, series.libraryId, it, vm.saveBlock, scope) }
    }
    var onBooks by remember(bookMatch?.id) { mutableStateOf(false) }
    val showBooks = onBooks && booksVm != null
    // an event collected as one series: each book looks for its own entry (from the link under the search)
    var eachVm by remember(series.id) { mutableStateOf<FindDetailsBooksViewModel?>(null) }
    val canEach by produceState(false, vm) { value = vm.canLookUpBooks() }
    AppDialog(
        modifier = Modifier.widthIn(max = 720.dp),
        onDismissRequest = onDismiss,
        header = {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                Text(stringResource(Res.string.find_details_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    // the sheet's own series (the page behind may be showing the preview)
                    vm.series.metadata.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp)) {
                if (booksVm != null) SeriesBooksTabs(booksVm, onBooks = showBooks, onChange = { onBooks = it })
                val each = eachVm
                when {
                    each != null -> BooksContent(each)
                    showBooks -> BooksContent(checkNotNull(booksVm))
                    saving is FindDetailsSheetViewModel.Saving.Saved ->
                        SavedContent(saving as FindDetailsSheetViewModel.Saving.Saved, undoing, vm.isKomga)
                    compare is FindDetailsSheetViewModel.Compare.None -> {
                        UndoLine(vm)
                        // above the results, where it's seen without scrolling past them
                        if (canEach) Text(
                            stringResource(Res.string.find_details_books_each_link),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    eachVm = factory.getFindDetailsBooksViewModel(
                                        series.id, series.libraryId, null, vm.saveBlock, scope,
                                    )
                                }
                                .padding(bottom = 12.dp),
                        )
                        SearchContent(vm)
                    }
                    // after Undo or Restore default from the saved screen: say so and stop there, not on a comparison
                    // ready to save again (which would write back what was just put back)
                    undoing is FindDetailsSheetViewModel.Undoing.Done -> Text(
                        stringResource(doneText(undoing as FindDetailsSheetViewModel.Undoing.Done)),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    else -> CompareContent(compare, saveBlock, vm::toggle)
                }
            }
        },
        controlButtons = {
            eachVm?.let { each ->
                BooksButtons(
                    each, onBack = { eachVm = null }, onDone = onDismiss,
                    backLabel = Res.string.find_details_compare_back,
                )
                return@AppDialog
            }
            if (showBooks) {
                BooksButtons(checkNotNull(booksVm), onBack = { onBooks = false }, onDone = onDismiss)
                return@AppDialog
            }
            // a failed save is said right above Save: below the comparison it was scrolled out of sight
            val failed = (saving as? FindDetailsSheetViewModel.Saving.Failed)
                ?.takeIf { compare !is FindDetailsSheetViewModel.Compare.None }
            Column(Modifier.fillMaxWidth()) {
                failed?.let {
                    ErrorNote(saveProblemText(it.problem), Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    when {
                        saving is FindDetailsSheetViewModel.Saving.Saved -> {
                            if (undoing !is FindDetailsSheetViewModel.Undoing.Done) {
                                val idle = undoing !is FindDetailsSheetViewModel.Undoing.Working
                                if (canRestore) {
                                    TextButton(onClick = vm::askRestore, enabled = idle) {
                                        Text(stringResource(Res.string.find_details_restore))
                                    }
                                }
                                TextButton(onClick = { vm.undo() }, enabled = idle) {
                                    Text(stringResource(Res.string.find_details_undo))
                                }
                            }
                            Button(onClick = onDismiss) { Text(stringResource(Res.string.find_details_done)) }
                        }
                        compare is FindDetailsSheetViewModel.Compare.None ->
                            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_off_back)) }
                        undoing is FindDetailsSheetViewModel.Undoing.Done -> {
                            TextButton(onClick = vm::cancelUndo) {
                                Text(stringResource(Res.string.find_details_look_again))
                            }
                            Button(onClick = onDismiss) { Text(stringResource(Res.string.find_details_done)) }
                        }
                        else -> {
                            TextButton(onClick = { vm.dismissSaveProblem(); vm.backToResults() }) {
                                Text(stringResource(Res.string.find_details_compare_back))
                            }
                            SaveButton(compare, canSave, saving is FindDetailsSheetViewModel.Saving.Working, vm::save)
                        }
                    }
                }
            }
        },
    )
}

/** Series | Books · 3: which part of the matched entry is being compared. */
@Composable
private fun SeriesBooksTabs(booksVm: FindDetailsBooksViewModel, onBooks: Boolean, onChange: (Boolean) -> Unit) {
    val books by booksVm.books.collectAsState()
    val count = (books as? FindDetailsBooksViewModel.Books.Ready)?.rows?.size
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        FilterChip(
            selected = !onBooks,
            onClick = { onChange(false) },
            label = { Text(stringResource(Res.string.find_details_tab_series)) },
        )
        FilterChip(
            selected = onBooks,
            onClick = { onChange(true) },
            label = {
                Text(
                    if (count != null) stringResource(Res.string.find_details_tab_books, count)
                    else stringResource(Res.string.find_details_books_tab_plain),
                )
            },
        )
    }
}

@Composable
private fun SaveButton(
    compare: FindDetailsSheetViewModel.Compare,
    canSave: Boolean,
    working: Boolean,
    onSave: () -> Unit,
) {
    val ready = compare as? FindDetailsSheetViewModel.Compare.Ready
    val anyTicked = ready?.fields?.any { it.ticked && !it.locked && !it.same } == true
    Button(onClick = onSave, enabled = canSave && anyTicked && !working) {
        if (working) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(Res.string.find_details_save_working), Modifier.padding(start = 8.dp))
        } else Text(stringResource(Res.string.find_details_compare_save))
    }
}

// ---------------------------------------------------------------- saved, and undo

@Composable
private fun SavedContent(
    saved: FindDetailsSheetViewModel.Saving.Saved,
    undoing: FindDetailsSheetViewModel.Undoing,
    isKomga: Boolean,
) {
    val source = saved.source
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        if (undoing is FindDetailsSheetViewModel.Undoing.Done) {
            Text(stringResource(doneText(undoing)), style = MaterialTheme.typography.titleMedium)
            return@Column
        }
        Text(stringResource(Res.string.find_details_saved_title, source), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                if (isKomga) Res.string.find_details_saved_body_komga else Res.string.find_details_saved_body,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        when (val skipped = saved.coverSkipped) {
            is FindDetailsSheetViewModel.SaveProblem.Cover -> ErrorNote(
                stringResource(Res.string.find_details_cover_skipped, problemText(skipped.source, skipped.problem)),
            )
            FindDetailsSheetViewModel.SaveProblem.CoverTooBig ->
                ErrorNote(stringResource(Res.string.find_details_cover_too_big_skipped))
            else -> {}
        }
        UndoProgressOrProblem(undoing)
    }
}

/** At the top of the search: the last save on this series, with Undo (also after a restart). */
@Composable
private fun UndoLine(vm: FindDetailsSheetViewModel) {
    val undo by vm.undoCopy.collectAsState()
    val original by vm.originalCopy.collectAsState()
    val undoing by vm.undoing.collectAsState()
    val booksSaved by vm.booksSaved.collectAsState()
    // books may have been saved on the Books tab since the sheet opened
    LaunchedEffect(Unit) { vm.refreshBooksSaved() }
    (undoing as? FindDetailsSheetViewModel.Undoing.Done)?.let { done ->
        InfoNote(stringResource(doneText(done)), Modifier.padding(bottom = 12.dp))
        return
    }
    val copy = undo ?: original ?: return
    val idle = undoing !is FindDetailsSheetViewModel.Undoing.Working
    Column(Modifier.padding(bottom = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow, cornerShape(14.dp))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                if (undo != null && booksSaved > 0) stringResource(
                    Res.string.find_details_undo_card_books, copy.source, dateText(copy.savedAt),
                    pluralStringResource(Res.plurals.local_libraries_book_count, booksSaved, booksSaved),
                )
                else if (undo != null) {
                    stringResource(Res.string.find_details_undo_card, copy.source, dateText(copy.savedAt))
                }
                else stringResource(Res.string.find_details_restore_card, dateText(copy.savedAt)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (vm.canRestore(undo, original)) {
                TextButton(onClick = vm::askRestore, enabled = idle) {
                    Text(stringResource(Res.string.find_details_restore))
                }
            }
            if (undo != null) {
                TextButton(onClick = { vm.undo() }, enabled = idle) {
                    Text(stringResource(Res.string.find_details_undo))
                }
            }
        }
        UndoProgressOrProblem(undoing)
    }
}

@Composable
private fun UndoProgressOrProblem(undoing: FindDetailsSheetViewModel.Undoing) {
    when (undoing) {
        FindDetailsSheetViewModel.Undoing.Working -> CircularProgressIndicator(Modifier.padding(top = 8.dp).size(20.dp))
        is FindDetailsSheetViewModel.Undoing.Failed ->
            ErrorNote(saveProblemText(undoing.problem), Modifier.padding(top = 8.dp))
        else -> {}
    }
}

private fun doneText(done: FindDetailsSheetViewModel.Undoing.Done): StringResource =
    if (done.restored) Res.string.find_details_restored else Res.string.find_details_undone

@Composable
private fun RestoreAskDialog(original: DetailsUndoCopy, onRestore: () -> Unit, onCancel: () -> Unit) {
    AppDialog(
        modifier = Modifier.widthIn(max = 520.dp),
        onDismissRequest = onCancel,
        header = {
            Text(
                stringResource(Res.string.find_details_restore_ask_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            )
        },
        content = {
            val names = original.fields.map { stringResource(undoFieldName(it)) }.joinToString(", ")
            Text(
                stringResource(Res.string.find_details_restore_ask_body, dateText(original.savedAt), names),
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.find_details_cancel)) }
                Button(onClick = onRestore) { Text(stringResource(Res.string.find_details_restore_confirm)) }
            }
        },
    )
}

@Composable
private fun UndoAskDialog(check: UndoCheck, onUndo: () -> Unit, onCancel: () -> Unit) {
    AppDialog(
        modifier = Modifier.widthIn(max = 520.dp),
        onDismissRequest = onCancel,
        header = {
            Text(
                stringResource(Res.string.find_details_undo_ask_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 24.dp)) {
                if (check.changedFields.isNotEmpty()) {
                    val names = check.changedFields.map { stringResource(undoFieldName(it)) }.joinToString(", ")
                    Text(stringResource(Res.string.find_details_undo_ask_fields, names))
                }
                if (check.changedBooks > 0) {
                    Text(stringResource(Res.string.find_details_undo_ask_books, check.changedBooks))
                }
            }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.find_details_cancel)) }
                Button(onClick = onUndo) { Text(stringResource(Res.string.find_details_undo_anyway)) }
            }
        },
    )
}

/** The undo copy's field names (as in the series' metadata file) in words. */
private fun undoFieldName(field: String): StringResource = when (field) {
    "title" -> Res.string.find_details_field_title
    "summary" -> Res.string.find_details_field_summary
    "status" -> Res.string.find_details_field_status
    "readingDirection" -> Res.string.find_details_field_direction
    "publisher" -> Res.string.find_details_field_publisher
    "genres" -> Res.string.find_details_field_genres
    "tags" -> Res.string.find_details_field_tags
    "totalBookCount" -> Res.string.find_details_field_total
    "alternateTitles" -> Res.string.find_details_field_alternative_titles
    else -> Res.string.find_details_field_links
}

@Composable
internal fun saveProblemText(problem: FindDetailsSheetViewModel.SaveProblem): String = when (problem) {
    FindDetailsSheetViewModel.SaveProblem.FolderMissing -> stringResource(Res.string.find_details_problem_folder)
    FindDetailsSheetViewModel.SaveProblem.CantWrite -> stringResource(Res.string.find_details_problem_write)
    FindDetailsSheetViewModel.SaveProblem.ServerUnreachable -> stringResource(Res.string.find_details_problem_server)
    is FindDetailsSheetViewModel.SaveProblem.Refused ->
        stringResource(Res.string.find_details_problem_refused, problem.status)
    FindDetailsSheetViewModel.SaveProblem.NotAllowed -> stringResource(Res.string.find_details_problem_not_allowed)
    FindDetailsSheetViewModel.SaveProblem.ChangedOnServer -> stringResource(Res.string.find_details_problem_changed)
    FindDetailsSheetViewModel.SaveProblem.PartlySaved -> stringResource(Res.string.find_details_problem_partly)
    FindDetailsSheetViewModel.SaveProblem.NeedsServer -> stringResource(Res.string.find_details_problem_needs_server)
    is FindDetailsSheetViewModel.SaveProblem.Cover ->
        stringResource(Res.string.find_details_problem_cover, problemText(problem.source, problem.problem))
    FindDetailsSheetViewModel.SaveProblem.CoverTooBig -> stringResource(Res.string.find_details_problem_cover_too_big)
}

/** Why Save is off, in words. */
internal fun saveBlockText(block: FindDetailsSheetViewModel.SaveBlock): StringResource = when (block) {
    FindDetailsSheetViewModel.SaveBlock.NOT_AVAILABLE -> Res.string.find_details_block_not_available
    FindDetailsSheetViewModel.SaveBlock.OFFLINE -> Res.string.find_details_block_offline
    FindDetailsSheetViewModel.SaveBlock.NOT_ADMIN -> Res.string.find_details_block_not_admin
}

/** "26 Nov 2026" in this device's time zone; the text as it is if it can't be read. */
internal fun dateText(iso: String): String = runCatching {
    val date = Instant.parse(iso).toLocalDateTime(TimeZone.currentSystemDefault()).date
    val month = date.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
    "${date.day} $month ${date.year}"
}.getOrDefault(iso.take(10))

@Composable
internal fun ErrorNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, cornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

// ---------------------------------------------------------------- not set up

@Composable
internal fun NotSetUpDialog(isOn: Boolean, onTurnOn: () -> Unit, onDismiss: () -> Unit) {
    val navigator = LocalNavigator.current
    AppDialog(
        modifier = Modifier.widthIn(max = 560.dp),
        onDismissRequest = onDismiss,
        header = {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(56.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, cornerShape(28.dp)),
                ) {
                    Icon(Icons.Outlined.ManageSearch, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(
                    stringResource(
                        if (isOn) Res.string.find_details_no_sources_title else Res.string.find_details_off_title,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 24.dp)) {
                Text(stringResource(Res.string.find_details_off_body), style = MaterialTheme.typography.bodyMedium)
                // on, but no source chosen yet: the sources are switched on one by one in Settings
                if (isOn) {
                    InfoNote(stringResource(Res.string.find_details_no_sources_body))
                    return@Column
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, cornerShape(14.dp))
                        .clickable(onClick = onTurnOn)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(stringResource(Res.string.find_details_off_switch), fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(Res.string.find_details_off_switch_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = false, onCheckedChange = { if (it) onTurnOn() })
                }
                InfoNote(stringResource(Res.string.find_details_off_sent))
            }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_off_back)) }
                Button(onClick = {
                    onDismiss()
                    navigator?.push(FindDetailsSettingsScreen())
                }) { Text(stringResource(Res.string.find_details_off_settings)) }
            }
        },
    )
}

// ---------------------------------------------------------------- search and results

@Composable
private fun SearchContent(vm: FindDetailsSheetViewModel) {
    val query by vm.query.collectAsState()
    val results by vm.results.collectAsState()
    SearchFields(
        query = query,
        onQueryChange = { vm.query.value = it },
        onSearch = { vm.query.value = it; vm.search(it) },
        results = results,
        askedSources = vm.askedSources,
        onChoose = vm::choose,
    )
}

/** The search box and what it found: the series window's, and a book's own when it looks for its own entry. */
@Composable
internal fun SearchFields(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    results: FindDetailsSheetViewModel.Results,
    askedSources: Int,
    onChoose: (Match) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = {
                Text(
                    stringResource(Res.string.find_details_search_label),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            modifier = Modifier.weight(1f),
        )
        Button(onClick = { onSearch(query) }) { Text(stringResource(Res.string.find_details_search_button)) }
    }
    when (val r = results) {
        FindDetailsSheetViewModel.Results.Idle -> {}
        FindDetailsSheetViewModel.Results.Searching -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(vertical = 24.dp),
        ) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(Res.string.find_details_searching))
        }
        is FindDetailsSheetViewModel.Results.Done -> {
            Problems(r.outcome.problems)
            // when no source answered, the lines above say why; "nothing found" would suggest another name
            val someAnswered = r.outcome.problems.size < askedSources
            if (r.outcome.matches.isEmpty() && someAnswered) {
                Text(
                    stringResource(Res.string.find_details_nothing),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            Suggestions(r.outcome.suggestions, onSearch)
            Column(Modifier.padding(top = 8.dp)) {
                r.outcome.matches.take(MAX_RESULTS).forEachIndexed { i, match ->
                    if (i > 0) HorizontalDivider()
                    ResultRow(match, onClick = { onChoose(match) })
                }
            }
        }
    }
}

private const val MAX_RESULTS = 25

@Composable
private fun Problems(problems: List<SourceResult.Failed>) {
    if (problems.isEmpty()) return
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        problems.forEach { p ->
            Text(
                problemText(p.source, p.problem),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
internal fun problemText(source: FinderSource, problem: SourceProblem): String {
    val res = when (problem) {
        is SourceProblem.Offline -> Res.string.find_details_problem_offline
        is SourceProblem.TimedOut -> Res.string.find_details_problem_timeout
        is SourceProblem.RateLimited -> Res.string.find_details_problem_rate
        is SourceProblem.BadKey -> if (problem.missing) Res.string.find_details_problem_no_key
        else Res.string.find_details_problem_bad_key
        is SourceProblem.ServerDown -> Res.string.find_details_problem_down
        is SourceProblem.BadAnswer -> Res.string.find_details_problem_answer
    }
    return stringResource(res, source.displayName)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(suggestions: List<String>, onTry: (String) -> Unit) {
    if (suggestions.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Text(stringResource(Res.string.find_details_try), style = MaterialTheme.typography.bodySmall)
        suggestions.forEach { s -> TextButton(onClick = { onTry(s) }) { Text(s) } }
    }
}

@Composable
private fun ResultRow(match: Match, onClick: () -> Unit) {
    val s = match.series
    val uriHandler = LocalUriHandler.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
    ) {
        Cover(s.coverUrl, width = 56)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    s.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                ConfidenceChip(match.confidence)
            }
            val kind = s.publisher ?: s.format?.let(::formatName)
            val facts = listOfNotNull(s.startYear?.toString(), kind, countText(s.source, s.count))
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            val reasons = reasonsText(match)
            if (reasons.isNotEmpty()) Text(
                reasons, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // the link back each source asks for
            s.url?.let { url ->
                Text(
                    stringResource(Res.string.find_details_open_source, s.source.displayName),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { uriHandler.openUri(url) }.padding(vertical = 2.dp),
                )
            }
        }
    }
}

/** "ONE_SHOT" -> "One-shot", "MANGA" -> "Manga", "Manhwa" stays. */
private fun formatName(format: String): String =
    format.lowercase().replace("one_shot", "one-shot").replace('_', ' ').replaceFirstChar { it.uppercase() }

@Composable
private fun countText(source: FinderSource, count: Int?): String? = count?.let {
    val text =
        if (source == FinderSource.COMICVINE) Res.plurals.find_details_issue_count
        else Res.plurals.find_details_volume_count
    pluralStringResource(text, it, it)
}

@Composable
internal fun ConfidenceChip(confidence: Confidence) {
    val (text, strong) = when (confidence) {
        Confidence.LINKED -> Res.string.find_details_linked to true
        Confidence.GOOD -> Res.string.find_details_good to true
        Confidence.MAYBE -> Res.string.find_details_maybe to false
    }
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(text),
        style = MaterialTheme.typography.labelSmall,
        color = if (strong) colors.onPrimaryContainer else colors.onSurfaceVariant,
        modifier = Modifier
            .background(if (strong) colors.primaryContainer else colors.surfaceContainerHigh, cornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun reasonsText(match: Match): String {
    val issues = match.series.source == FinderSource.COMICVINE
    return match.reasons.mapNotNull { r ->
        when (r) {
            MatchReason.Linked -> null
            MatchReason.SameTitle -> stringResource(Res.string.find_details_reason_same_title)
            MatchReason.SimilarTitle -> stringResource(Res.string.find_details_reason_similar_title)
            is MatchReason.SameYear -> r.year.toString()
            is MatchReason.CloseYear -> stringResource(Res.string.find_details_reason_close_year, r.year)
            is MatchReason.OtherYear -> stringResource(Res.string.find_details_reason_other_year, r.year)
            is MatchReason.Count -> pluralStringResource(
                if (issues) Res.plurals.find_details_reason_issues else Res.plurals.find_details_reason_volumes,
                r.total, r.have, r.total,
            )
            is MatchReason.TooFew -> stringResource(
                Res.string.find_details_reason_too_few,
                pluralStringResource(
                    if (issues) Res.plurals.find_details_issue_count else Res.plurals.find_details_volume_count,
                    r.total, r.total,
                ),
                pluralStringResource(Res.plurals.local_libraries_book_count, r.have, r.have),
            )
            MatchReason.SamePublisher -> stringResource(Res.string.find_details_reason_publisher)
            MatchReason.SameWriter -> stringResource(Res.string.find_details_reason_writer)
            MatchReason.LikelyTranslation -> stringResource(Res.string.find_details_reason_edition)
            is MatchReason.Format -> formatName(r.format).lowercase()
            MatchReason.CollectedEdition -> stringResource(Res.string.find_details_reason_collected)
        }
    }.joinToString(" · ")
}

@Composable
internal fun Cover(url: String?, width: Int) {
    val shape = cornerShape(6.dp)
    val size = Modifier.width(width.dp).height((width * 1.5).dp)
    Box(size.background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)) {
        if (url != null) AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(width.dp).height((width * 1.5).dp),
        )
    }
}

// ---------------------------------------------------------------- the comparison

@Composable
private fun CompareContent(
    state: FindDetailsSheetViewModel.Compare,
    saveBlock: FindDetailsSheetViewModel.SaveBlock?,
    onToggle: (FieldChoice.Field, Boolean) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val match = when (state) {
        is FindDetailsSheetViewModel.Compare.Loading -> state.match
        is FindDetailsSheetViewModel.Compare.Ready -> state.match
        is FindDetailsSheetViewModel.Compare.Failed -> state.match
        FindDetailsSheetViewModel.Compare.None -> return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Cover(match.series.coverUrl, width = 72)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(match.series.title, style = MaterialTheme.typography.titleMedium)
            match.series.url?.let { url ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.clickable { uriHandler.openUri(url) },
                ) {
                    Text(
                        stringResource(Res.string.find_details_compare_from, match.series.source.displayName),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
    when (state) {
        is FindDetailsSheetViewModel.Compare.Loading -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(vertical = 16.dp),
        ) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(Res.string.find_details_compare_loading))
        }
        is FindDetailsSheetViewModel.Compare.Failed -> Text(
            stringResource(Res.string.find_details_compare_failed, problemText(match.series.source, state.problem)),
            color = MaterialTheme.colorScheme.error,
        )
        is FindDetailsSheetViewModel.Compare.Ready -> {
            Text(
                stringResource(Res.string.find_details_compare_intro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.fields.forEach { f ->
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                FieldRow(f, onToggle)
            }
            if (state.details.people.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text(
                    stringResource(
                        Res.string.find_details_compare_people,
                        state.details.people.joinToString(", ") { p -> p.role?.let { "${p.name} ($it)" } ?: p.name },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    stringResource(Res.string.find_details_compare_people_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            saveBlock?.let { block ->
                InfoNote(stringResource(saveBlockText(block)), Modifier.padding(top = 12.dp))
            }
        }
        FindDetailsSheetViewModel.Compare.None -> {}
    }
}

@Composable
private fun FieldRow(f: FieldChoice, onToggle: (FieldChoice.Field, Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        when {
            f.locked -> Icon(
                Icons.Outlined.Lock, null, Modifier.padding(12.dp).size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            f.same -> Box(Modifier.size(44.dp))
            else -> Checkbox(checked = f.ticked, onCheckedChange = { onToggle(f.field, it) })
        }
        Column(
            Modifier.weight(1f).padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(fieldName(f.field)), fontWeight = FontWeight.Medium)
            if (f.field == FieldChoice.Field.COVER) {
                Cover(f.found, width = 96)
                return@Column
            }
            val small = MaterialTheme.typography.bodySmall
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            if (f.current.isBlank()) {
                Text(stringResource(Res.string.find_details_compare_empty), style = small, color = muted)
            } else Text(
                stringResource(Res.string.find_details_compare_now, display(f.field, f.current)),
                style = small, color = muted, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
            when {
                f.locked -> Text(stringResource(Res.string.find_details_compare_locked), style = small, color = muted)
                f.same -> Text(stringResource(Res.string.find_details_compare_same), style = small, color = muted)
                else -> Text(
                    stringResource(Res.string.find_details_compare_found, display(f.field, f.found)),
                    style = small, maxLines = 6, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun fieldName(field: FieldChoice.Field): StringResource = when (field) {
    FieldChoice.Field.TITLE -> Res.string.find_details_field_title
    FieldChoice.Field.ALTERNATIVE_TITLES -> Res.string.find_details_field_alternative_titles
    FieldChoice.Field.SUMMARY -> Res.string.find_details_field_summary
    FieldChoice.Field.STATUS -> Res.string.find_details_field_status
    FieldChoice.Field.PUBLISHER -> Res.string.find_details_field_publisher
    FieldChoice.Field.GENRES -> Res.string.find_details_field_genres
    FieldChoice.Field.TAGS -> Res.string.find_details_field_tags
    FieldChoice.Field.TOTAL_BOOK_COUNT -> Res.string.find_details_field_total
    FieldChoice.Field.READING_DIRECTION -> Res.string.find_details_field_direction
    FieldChoice.Field.LINK -> Res.string.find_details_field_link
    FieldChoice.Field.COVER -> Res.string.find_details_field_cover
}

/** Status and reading direction in words; everything else as it is. */
@Composable
private fun display(field: FieldChoice.Field, value: String): String = when (field) {
    FieldChoice.Field.STATUS -> when (value) {
        "ONGOING" -> stringResource(Res.string.find_details_status_ongoing)
        "ENDED" -> stringResource(Res.string.find_details_status_ended)
        "HIATUS" -> stringResource(Res.string.find_details_status_hiatus)
        "ABANDONED" -> stringResource(Res.string.find_details_status_abandoned)
        else -> value
    }
    FieldChoice.Field.READING_DIRECTION -> when (value) {
        "RIGHT_TO_LEFT" -> stringResource(Res.string.find_details_direction_rtl)
        "LEFT_TO_RIGHT" -> stringResource(Res.string.find_details_direction_ltr)
        "WEBTOON" -> stringResource(Res.string.find_details_direction_webtoon)
        "VERTICAL" -> stringResource(Res.string.find_details_direction_vertical)
        else -> value
    }
    else -> value
}

@Composable
internal fun InfoNote(text: String, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer, cornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
