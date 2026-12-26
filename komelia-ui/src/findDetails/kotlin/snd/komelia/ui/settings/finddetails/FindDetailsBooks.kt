// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.finder.BookCandidate
import snd.komelia.finder.BookReason
import snd.komelia.finder.FinderSource
import snd.komelia.finder.GateUsage
import kotlinx.coroutines.launch
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.theme.cornerShape
import snd.komga.client.book.KomgaBookId

/**
 * "Find details…" from a book's own menu: just that book, matched within the entry its series is linked to, opening
 * on its comparison. A series not matched yet says to find details for the series first.
 */
@Composable
fun FindDetailsBookSheet(book: KomeliaBook, onDismiss: () -> Unit) {
    val factory = LocalViewModelFactory.current.findDetailsModels
    val scope = rememberCoroutineScope()
    val enabled by factory.findDetailsReady().collectAsState(initial = true)
    val isOn by factory.findDetailsEnabled().collectAsState(initial = true)
    if (!enabled) {
        NotSetUpDialog(isOn, onTurnOn = { scope.launch { factory.turnOnFindDetails() } }, onDismiss = onDismiss)
        return
    }
    // null while it's being set up; a missing view model once tried: no series match, so the book looks for its own
    // entry (an event collected as one series is several ComicVine entries)
    var setup by remember(book.id) { mutableStateOf<Pair<FindDetailsBooksViewModel?, Boolean>?>(null) }
    var search by remember(book.id) { mutableStateOf<FindDetailsBookSearch?>(null) }
    LaunchedEffect(book.id) {
        val linked = factory.getFindDetailsBookViewModel(book, scope)
        if (linked == null) search = factory.getFindDetailsBookSearch(book, scope)
        setup = linked to true
    }
    val chosen = search?.chosen?.collectAsState()?.value
    val vm = setup?.first ?: chosen
    AppDialog(
        modifier = Modifier.widthIn(max = 720.dp),
        onDismissRequest = onDismiss,
        header = {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                Text(stringResource(Res.string.find_details_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    book.metadata.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp)) {
                val s = search
                when {
                    setup == null -> CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp))
                    vm != null -> BooksContent(vm)
                    s != null -> BookSearchContent(s)
                    else -> InfoNote(stringResource(Res.string.find_details_book_no_series))
                }
            }
        },
        controlButtons = {
            val s = search
            if (vm != null && s != null && chosen != null) {
                // the book's own entry: back to the search results
                BooksButtons(vm, onBack = s::back, onDone = onDismiss, backLabel = Res.string.find_details_compare_back)
            } else if (vm != null) {
                BooksButtons(vm, onBack = onDismiss, onDone = onDismiss)
            } else Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_off_back)) }
            }
        },
    )
}

/** A book looking for its own ComicVine entry: what this is, then the search box and what it found. */
@Composable
private fun BookSearchContent(search: FindDetailsBookSearch) {
    val query by search.query.collectAsState()
    val results by search.results.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.find_details_book_own_entry),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SearchFields(
            query = query,
            onQueryChange = { search.query.value = it },
            onSearch = { search.query.value = it; search.search(it) },
            results = results,
            askedSources = 1,
            onChoose = search::choose,
        )
    }
}

/** "Pick another…" when each book is its own entry: a search for [bookId]'s entry; choosing one re-matches it. */
@Composable
private fun EntrySearchDialog(vm: FindDetailsBooksViewModel, bookId: KomgaBookId) {
    val scope = rememberCoroutineScope()
    val search = remember(bookId) { vm.entrySearch(bookId, scope) } ?: return
    val query by search.query.collectAsState()
    val results by search.results.collectAsState()
    AppDialog(
        modifier = Modifier.widthIn(max = 720.dp),
        onDismissRequest = { vm.searchingFor.value = null },
        header = {
            Text(
                stringResource(Res.string.find_details_books_each_search_title, search.book.metadata.title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            )
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp)) {
                SearchFields(
                    query = query,
                    onQueryChange = { search.query.value = it },
                    onSearch = { search.query.value = it; search.search(it) },
                    results = results,
                    askedSources = 1,
                    onChoose = search::choose,
                )
            }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = { vm.searchingFor.value = null }) {
                    Text(stringResource(Res.string.find_details_cancel))
                }
            }
        },
    )
}

/** The Books tab of the sheet: the list, or one book's comparison when one is open. */
@Composable
internal fun BooksContent(vm: FindDetailsBooksViewModel) {
    val open by vm.open.collectAsState()
    val picking by vm.picking.collectAsState()
    picking?.let { PickDialog(vm, it) }
    val searchingFor by vm.searchingFor.collectAsState()
    searchingFor?.let { EntrySearchDialog(vm, it) }
    val saving by vm.saving.collectAsState()
    when {
        saving is FindDetailsBooksViewModel.Saving.Saved ->
            SavedBooks(saving as FindDetailsBooksViewModel.Saving.Saved, vm)
        saving is FindDetailsBooksViewModel.Saving.Undone -> Text(
            stringResource(
                if (vm.single) Res.string.find_details_book_undone else Res.string.find_details_books_undone,
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        open != null -> BookCompare(vm, open!!)
        else -> BookList(vm)
    }
}

/** The Books tab's buttons, with a failed save said right above them (where it can't be scrolled away). */
@Composable
internal fun BooksButtons(
    vm: FindDetailsBooksViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit,
    backLabel: StringResource? = null,
) {
    val saving by vm.saving.collectAsState()
    val open by vm.open.collectAsState()
    val books by vm.books.collectAsState()
    val block by vm.saveBlock.collectAsState()
    Column(Modifier.fillMaxWidth()) {
        (saving as? FindDetailsBooksViewModel.Saving.Failed)?.let {
            ErrorNote(saveProblemText(it.problem), Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            when {
                saving is FindDetailsBooksViewModel.Saving.Saved -> {
                    val undoing by vm.undoing.collectAsState()
                    TextButton(onClick = vm::undo, enabled = !undoing && block == null) {
                        Text(stringResource(Res.string.find_details_undo))
                    }
                    Button(onClick = onDone) { Text(stringResource(Res.string.find_details_done)) }
                }
                saving is FindDetailsBooksViewModel.Saving.Undone -> {
                    TextButton(onClick = vm::lookAgain) { Text(stringResource(Res.string.find_details_look_again)) }
                    Button(onClick = onDone) { Text(stringResource(Res.string.find_details_done)) }
                }
                open != null && !vm.single -> Button(onClick = vm::closeBook) {
                    Text(stringResource(Res.string.find_details_books_back))
                }
                else -> {
                    TextButton(onClick = { vm.dismissProblem(); onBack() }) {
                        Text(
                            stringResource(
                                backLabel
                                    ?: if (vm.single) Res.string.find_details_cancel
                                    else Res.string.find_details_compare_back,
                            ),
                        )
                    }
                    // one book: its own window is the tick, the comparison below says what changes
                    val count = (books as? FindDetailsBooksViewModel.Books.Ready)
                        ?.rows?.count { (it.ticked || vm.single) && it.candidate != null } ?: 0
                    // one book: only when its comparison has something ticked that would change it
                    val changes = !vm.single || (open as? FindDetailsBooksViewModel.Open.Ready)
                        ?.choices?.any { it.ticked && !it.locked && !it.same } == true
                    val working = saving is FindDetailsBooksViewModel.Saving.Working
                    Button(onClick = vm::save, enabled = count > 0 && changes && !working && block == null) {
                        if (working) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else if (vm.single) Text(stringResource(Res.string.find_details_book_save))
                        else Text(stringResource(Res.string.find_details_books_save, count))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookList(vm: FindDetailsBooksViewModel) {
    val books by vm.books.collectAsState()
    val usage by vm.usage.collectAsState()
    val block by vm.saveBlock.collectAsState()
    val undone by vm.undone.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (undone) InfoNote(stringResource(Res.string.find_details_books_undone))
        if (!vm.single) BooksUndoLine(vm)
        usage?.let { UsageLine(it) }
        when (val b = books) {
            FindDetailsBooksViewModel.Books.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 16.dp),
            ) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(stringResource(Res.string.find_details_books_loading))
            }
            is FindDetailsBooksViewModel.Books.Searching -> Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 16.dp),
            ) {
                Text(stringResource(Res.string.find_details_books_each_searching, b.done, b.total))
                // the usage line above counts down to the next lookup
                if (b.waiting) InfoNote(stringResource(Res.string.find_details_books_each_waiting))
                LinearProgressIndicator(
                    progress = { if (b.total == 0) 0f else b.done.toFloat() / b.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is FindDetailsBooksViewModel.Books.Failed -> Text(
                stringResource(Res.string.find_details_books_failed, problemText(vm.source, b.problem)),
                color = MaterialTheme.colorScheme.error,
            )
            is FindDetailsBooksViewModel.Books.Ready -> {
                Text(
                    when {
                        vm.eachOwnEntry -> stringResource(Res.string.find_details_books_each_note)
                        b.collected -> stringResource(Res.string.find_details_books_collected, vm.source.displayName)
                        else -> stringResource(Res.string.find_details_books_issues)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (b.canSwitch) Text(
                    stringResource(
                        if (b.collected) Res.string.find_details_books_use_issues
                        else Res.string.find_details_books_use_collected,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { vm.load(collected = !b.collected) }.padding(vertical = 6.dp),
                )
                // collected editions are entries of their own: each book compared or saved costs two lookups, not one
                if (b.collected || b.canSwitch) {
                    val books = b.rows.size
                    Text(
                        stringResource(
                            Res.string.find_details_books_collected_cost, books * 2, books, usage?.limit ?: CV_HOURLY,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                b.rows.forEach { row ->
                    HorizontalDivider()
                    BookRow(
                        row,
                        onTick = { vm.tick(row.book.id, it) },
                        // each book its own entry: pick by searching for the book's entry
                        onPick = {
                            if (vm.eachOwnEntry) vm.searchingFor.value = row.book.id else vm.picking.value = row.book.id
                        },
                        onOpen = { vm.openBook(row.book.id) },
                    )
                }
                HorizontalDivider()
                FieldChips(vm)
                block?.let { InfoNote(stringResource(saveBlockText(it)), Modifier.padding(top = 4.dp)) }
            }
        }
    }
}

@Composable
private fun BookRow(
    row: FindDetailsBooksViewModel.Row,
    onTick: (Boolean) -> Unit,
    onPick: () -> Unit,
    onOpen: () -> Unit,
) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = row.ticked, onCheckedChange = onTick, enabled = row.candidate != null)
        Column(
            Modifier.weight(1f).padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                row.book.metadata.title,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val c = row.candidate
            if (c == null) {
                Text(stringResource(Res.string.find_details_books_no_match), style = small, color = muted)
            } else {
                val entry = row.entry?.let { "${it.title} " }.orEmpty()
                Text("→ $entry${candidateName(c)}", style = small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.quality?.let { ConfidenceChip(it) }
                    Text(reasonsText(row), style = small, color = muted)
                }
                row.problem?.let {
                    Text(
                        stringResource(
                            Res.string.find_details_books_each_failed,
                            problemText(FinderSource.COMICVINE, it),
                        ),
                        style = small,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (row.saved) {
                    Text(stringResource(Res.string.find_details_books_already_saved), style = small, color = muted)
                }
            }
            Text(
                stringResource(Res.string.find_details_books_pick_another),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onPick).padding(vertical = 4.dp),
            )
        }
        if (row.candidate != null) IconButton(onClick = onOpen) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = row.book.metadata.title)
        }
    }
}

@Composable
private fun reasonsText(row: FindDetailsBooksViewModel.Row): String {
    if (row.reasons.isEmpty()) return stringResource(Res.string.find_details_books_picked)
    return row.reasons.map { stringResource(reasonName(it)) }.joinToString(", ")
}

private fun reasonName(r: BookReason): StringResource = when (r) {
    BookReason.SAME_NUMBER -> Res.string.find_details_books_reason_number
    BookReason.SAME_TITLE -> Res.string.find_details_books_reason_title
    BookReason.SIMILAR_TITLE -> Res.string.find_details_books_reason_similar
    BookReason.SAME_YEAR -> Res.string.find_details_books_reason_year
}

/** "Blade Runner 2019: Los Angeles · 2019" or "#3 · 2019-10-01". */
private fun candidateName(c: BookCandidate): String = when (c) {
    is BookCandidate.Collected -> listOfNotNull(c.edition.title, c.year?.toString()).joinToString(" · ")
    is BookCandidate.Issue -> listOfNotNull(
        "#${c.issue.number ?: "?"}" + (c.issue.title?.let { " $it" } ?: ""),
        // the date that would be saved as its release date (on sale), not the cover's month
        c.issue.storeDate ?: c.issue.coverDate,
    ).joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldChips(vm: FindDetailsBooksViewModel) {
    val fields by vm.fields.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        Text(stringResource(Res.string.find_details_books_fields), fontWeight = FontWeight.Medium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BookChoice.Field.entries.forEach { f ->
                FilterChip(
                    selected = f in fields,
                    onClick = { vm.toggleField(f, f !in fields) },
                    label = { Text(stringResource(bookFieldName(f))) },
                )
            }
        }
        Text(
            stringResource(Res.string.find_details_books_fields_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UsageLine(usage: GateUsage) {
    val next = usage.nextFreeIn
    val text = if (next != null) {
        val s = next.inWholeSeconds.coerceAtLeast(0)
        stringResource(
            Res.string.find_details_books_usage_full, usage.limit,
            "${s / SECONDS_PER_MINUTE}:${(s % SECONDS_PER_MINUTE).toString().padStart(2, '0')}",
        )
    } else stringResource(Res.string.find_details_books_usage, usage.used, usage.limit)
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (next != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BooksUndoLine(vm: FindDetailsBooksViewModel) {
    val undo by vm.undoCopy.collectAsState()
    val undoing by vm.undoing.collectAsState()
    val problem by vm.undoProblem.collectAsState()
    val block by vm.saveBlock.collectAsState()
    val bookUndo by vm.bookUndo.collectAsState()
    val copy = undo ?: return
    // a book's own sheet: only when this book has something to put back, and Undo is for it alone
    if (vm.single && bookUndo == null) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, cornerShape(14.dp))
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            if (vm.single) stringResource(Res.string.find_details_book_undo_line)
            else stringResource(Res.string.find_details_books_undo_line, copy.source, dateText(copy.savedAt)),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = vm::undo, enabled = !undoing && block == null) {
            Text(stringResource(Res.string.find_details_undo))
        }
    }
    // said beside the Undo just pressed
    problem?.let { ErrorNote(saveProblemText(it)) }
}

@Composable
private fun SavedBooks(saved: FindDetailsBooksViewModel.Saving.Saved, vm: FindDetailsBooksViewModel) {
    val problem by vm.undoProblem.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (vm.single) stringResource(Res.string.find_details_book_saved, vm.source.displayName)
            else pluralStringResource(
                Res.plurals.find_details_books_saved, saved.count, saved.count, vm.source.displayName,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(
                if (vm.single) Res.string.find_details_book_saved_body else Res.string.find_details_books_saved_body,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (vm.keptInApp.collectAsState().value) {
            Text(
                stringResource(Res.string.find_details_undo_komga_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (saved.coverTooBig) ErrorNote(stringResource(Res.string.find_details_books_cover_too_big))
        problem?.let { ErrorNote(saveProblemText(it)) }
    }
}

// ---------------------------------------------------------------- one book

@Composable
private fun BookCompare(vm: FindDetailsBooksViewModel, open: FindDetailsBooksViewModel.Open) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bookId = when (open) {
        is FindDetailsBooksViewModel.Open.Loading -> open.bookId
        is FindDetailsBooksViewModel.Open.Ready -> open.bookId
        is FindDetailsBooksViewModel.Open.Failed -> open.bookId
    }
    val books by vm.books.collectAsState()
    val row = (books as? FindDetailsBooksViewModel.Books.Ready)?.rows?.firstOrNull { it.book.id == bookId }
    val undone by vm.undone.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // a book's own sheet opens here, so its Undo is here too (fork: it had none once the book was saved)
        if (vm.single) {
            if (undone) InfoNote(stringResource(Res.string.find_details_book_undone))
            BooksUndoLine(vm)
        }
        row?.let { r ->
            Text(r.book.metadata.title, style = MaterialTheme.typography.titleMedium)
            r.candidate?.let { Text("→ ${candidateName(it)}", style = small, color = muted) }
            Text(
                stringResource(Res.string.find_details_books_not_this),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { vm.picking.value = bookId }.padding(vertical = 4.dp),
            )
        }
        when (open) {
            is FindDetailsBooksViewModel.Open.Loading -> CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp))
            is FindDetailsBooksViewModel.Open.Failed -> Text(
                stringResource(Res.string.find_details_compare_failed, problemText(vm.source, open.problem)),
                color = MaterialTheme.colorScheme.error,
            )
            is FindDetailsBooksViewModel.Open.Ready -> open.choices.forEach { c ->
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                if (c.field == BookChoice.Field.COVER) {
                    CoverChoice(c, open, vm)
                } else BookFieldRow(c) { on -> vm.toggleBookField(c.field, on) }
            }
        }
    }
}

@Composable
private fun BookFieldRow(c: BookChoice, onToggle: (Boolean) -> Unit) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        when {
            c.locked -> Icon(Icons.Outlined.Lock, null, Modifier.padding(12.dp).size(20.dp), tint = muted)
            c.same -> Box(Modifier.size(44.dp))
            else -> Checkbox(checked = c.ticked, onCheckedChange = onToggle)
        }
        Column(
            Modifier.weight(1f).padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(bookFieldName(c.field)), fontWeight = FontWeight.Medium)
            if (c.current.isBlank()) {
                Text(stringResource(Res.string.find_details_compare_empty), style = small, color = muted)
            } else Text(
                stringResource(Res.string.find_details_compare_now, c.current),
                style = small, color = muted, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
            when {
                c.locked -> Text(stringResource(Res.string.find_details_compare_locked), style = small, color = muted)
                c.same -> Text(stringResource(Res.string.find_details_compare_same), style = small, color = muted)
                else -> Text(
                    stringResource(Res.string.find_details_compare_found, c.found),
                    style = small, maxLines = 6, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverChoice(c: BookChoice, open: FindDetailsBooksViewModel.Open.Ready, vm: FindDetailsBooksViewModel) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = c.ticked, onCheckedChange = { vm.toggleBookField(c.field, it) })
        Column(
            Modifier.weight(1f).padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(bookFieldName(c.field)), fontWeight = FontWeight.Medium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                open.details.covers.forEachIndexed { i, url ->
                    val selected = c.ticked && i == open.cover
                    val ring = if (selected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, cornerShape(6.dp))
                    } else Modifier
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { vm.chooseCover(i) })
                            .then(ring)
                            .padding(2.dp),
                    ) {
                        Cover(url, width = 56)
                        Text(
                            if (i == 0) stringResource(Res.string.find_details_book_cover_main)
                            else stringResource(Res.string.find_details_book_cover_variant, i),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

private fun bookFieldName(f: BookChoice.Field): StringResource = when (f) {
    BookChoice.Field.SUMMARY -> Res.string.find_details_book_field_summary
    BookChoice.Field.RELEASE_DATE -> Res.string.find_details_book_field_release_date
    BookChoice.Field.PEOPLE -> Res.string.find_details_book_field_people
    BookChoice.Field.LINK -> Res.string.find_details_book_field_link
    BookChoice.Field.TITLE -> Res.string.find_details_book_field_title
    BookChoice.Field.COVER -> Res.string.find_details_book_field_cover
}

// ---------------------------------------------------------------- pick another

@Composable
private fun PickDialog(vm: FindDetailsBooksViewModel, bookId: KomgaBookId) {
    val books by vm.books.collectAsState()
    val ready = books as? FindDetailsBooksViewModel.Books.Ready ?: return
    val row = ready.rows.firstOrNull { it.book.id == bookId } ?: return
    // what other books already have is still offered: picking it here moves it to this book
    var picked by remember(bookId) { mutableStateOf(row.candidate) }
    AppDialog(
        modifier = Modifier.widthIn(max = 560.dp),
        onDismissRequest = { vm.picking.value = null },
        header = {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                Text(
                    stringResource(Res.string.find_details_books_pick_title),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(row.book.metadata.title, style = MaterialTheme.typography.bodyMedium)
            }
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp)) {
                ready.candidates.forEach { c ->
                    PickRow(selected = picked == c, onClick = { picked = c }) {
                        Cover(c.coverUrl, width = 36)
                        Text(candidateName(c), modifier = Modifier.weight(1f))
                    }
                }
                PickRow(selected = picked == null, onClick = { picked = null }) {
                    Column {
                        Text(stringResource(Res.string.find_details_books_pick_none), fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(Res.string.find_details_books_pick_none_note),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = { vm.picking.value = null }) {
                    Text(stringResource(Res.string.find_details_cancel))
                }
                Button(onClick = { vm.pick(bookId, picked) }) {
                    Text(stringResource(Res.string.find_details_books_pick_use))
                }
            }
        },
    )
}

@Composable
private fun PickRow(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        content()
    }
}

private const val SECONDS_PER_MINUTE = 60

/** ComicVine's hourly allowance as the app keeps it, when the live count isn't known yet. */
private const val CV_HOURLY = 180
