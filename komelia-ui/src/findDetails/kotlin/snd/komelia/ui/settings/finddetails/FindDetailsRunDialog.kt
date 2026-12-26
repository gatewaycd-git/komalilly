// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_libraries_book_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_run_skipped
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_run_hours_minutes
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_run_minutes
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog
import org.jetbrains.compose.resources.pluralStringResource
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Duration

/**
 * "Find details for this library…": starts a run over the library's series (board 14), then the review list while
 * and after it runs (board 15). A run already going (for any library) is shown instead of starting another.
 */
@Composable
fun FindDetailsRunDialog(libraryId: KomgaLibraryId, libraryName: String, onDismiss: () -> Unit) {
    val target = remember(libraryId, libraryName) {
        RunTarget(libraryId.value, libraryName) { vm -> vm.librarySeries(libraryId) }
    }
    FindDetailsRunDialog(target, onDismiss)
}

/** "Find details…" on the series chosen in Browse (long press): a run over just those. */
@Composable
fun FindDetailsRunDialog(series: List<KomeliaSeries>, onDismiss: () -> Unit) {
    val name = pluralStringResource(Res.plurals.find_details_run_selected, series.size, series.size)
    val target = remember(series, name) {
        RunTarget("selection:" + series.joinToString(",") { it.id.value }, name, chosen = true) { series }
    }
    FindDetailsRunDialog(target, onDismiss)
}

@Composable
private fun FindDetailsRunDialog(target: RunTarget, onDismiss: () -> Unit) {
    val library = target
    val factory = LocalViewModelFactory.current.findDetailsModels
    val scope = rememberCoroutineScope()
    // off, or on with no source switched on yet: say what's missing instead of a run that can't find anything
    val ready by factory.findDetailsReady().collectAsState(initial = true)
    if (!ready) {
        val isOn by factory.findDetailsEnabled().collectAsState(initial = true)
        NotSetUpDialog(isOn, onTurnOn = { scope.launch { factory.turnOnFindDetails() } }, onDismiss = onDismiss)
        return
    }
    val vm = remember { factory.getFindDetailsRunViewModel(scope) }
    if (vm == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val state by vm.state.collectAsState()
    AppDialog(
        modifier = Modifier.widthIn(max = 720.dp),
        onDismissRequest = onDismiss,
        header = {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                Text(
                    stringResource(Res.string.find_details_run_title, state?.label ?: library.name),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp)) {
                if (state == null) StartContent(vm, library) else ReviewContent(vm)
            }
        },
        controlButtons = {
            Column(Modifier.fillMaxWidth()) {
                if (state == null) StartButtons(vm, library, onDismiss) else ReviewButtons(vm, onDismiss)
            }
        },
    )
}

// ---------------------------------------------------------------- start (board 14)

/** The start window's choices, shared by its content and its buttons. */
private class StartChoice {
    var onlyEmpty by mutableStateOf(true)
    var withBooks by mutableStateOf(false)
    var withCovers by mutableStateOf(false)
    var counts by mutableStateOf<Pair<Int, Int>?>(null)
    /** The series counted, started over by Start. */
    var series by mutableStateOf<List<KomeliaSeries>>(emptyList())
    /** Counting the library's series failed (server unreachable, ...); shown with a way to try again. */
    var countFailed by mutableStateOf(false)
    var countTry by mutableIntStateOf(0)
}

private val startChoices = mutableMapOf<String, StartChoice>()

/** What the run is started for: a library (local or Komga) or the series chosen in Browse, and how to get them. */
private class RunTarget(
    val key: String,
    val name: String,
    /** The series chosen in Browse, not a whole library. */
    val chosen: Boolean = false,
    val load: suspend (FindDetailsRunViewModel) -> List<KomeliaSeries>,
)

private fun choiceFor(target: RunTarget) = startChoices.getOrPut(target.key) { StartChoice() }

@Composable
private fun StartContent(vm: FindDetailsRunViewModel, library: RunTarget) {
    val choice = remember(library.key) { choiceFor(library) }
    LaunchedEffect(library.key, choice.countTry) {
        choice.countFailed = false
        val all = runCatching { library.load(vm) }.getOrNull()
        choice.series = all.orEmpty()
        choice.counts = all?.let { it.size to it.count { s -> s.metadata.summary.isBlank() } }
        choice.countFailed = all == null
    }
    val usage by vm.usage.collectAsState()
    val small = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.find_details_run_intro), style = MaterialTheme.typography.bodyMedium)
        val counts = choice.counts
        if (counts == null) {
            if (choice.countFailed) {
                Text(
                    stringResource(Res.string.find_details_run_count_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = { choice.countTry++ }) { Text(stringResource(Res.string.find_details_try_again)) }
            } else {
                CircularProgressIndicator(Modifier.size(24.dp))
            }
            return@Column
        }
        Text(stringResource(Res.string.find_details_run_which), fontWeight = FontWeight.Medium)
        Choice(choice.onlyEmpty, { choice.onlyEmpty = true },
            stringResource(Res.string.find_details_run_only_empty, counts.second))
        Choice(!choice.onlyEmpty, { choice.onlyEmpty = false },
            stringResource(
                if (library.chosen) Res.string.find_details_run_all_chosen else Res.string.find_details_run_all,
                counts.first,
            ))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(choice.withBooks, role = Role.Checkbox) { choice.withBooks = it },
        ) {
            Checkbox(checked = choice.withBooks, onCheckedChange = null)
            Text(stringResource(Res.string.find_details_run_books), Modifier.padding(start = 8.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(choice.withCovers, role = Role.Checkbox) { choice.withCovers = it },
        ) {
            Checkbox(checked = choice.withCovers, onCheckedChange = null)
            Text(stringResource(Res.string.find_details_run_covers), Modifier.padding(start = 8.dp))
        }
        val lookups = if (choice.onlyEmpty) counts.second else counts.first
        usage?.let { u ->
            val hours = lookups / u.limit.coerceAtLeast(1)
            val minutes = (lookups % u.limit.coerceAtLeast(1)) * MINUTES_PER_HOUR / u.limit.coerceAtLeast(1)
            InfoNote(
                stringResource(
                    Res.string.find_details_run_estimate, lookups, u.limit,
                    if (hours > 0) stringResource(Res.string.find_details_run_hours_minutes, hours, minutes)
                    else stringResource(Res.string.find_details_run_minutes, minutes.coerceAtLeast(1)),
                ),
            )
        }
        Text(stringResource(Res.string.find_details_run_keeps_going), style = small)
    }
}

@Composable
private fun Choice(selected: Boolean, onClick: () -> Unit, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun StartButtons(vm: FindDetailsRunViewModel, library: RunTarget, onDismiss: () -> Unit) {
    val choice = remember(library.key) { choiceFor(library) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_cancel)) }
        Button(
            onClick = {
                tabPicked = false
                vm.start(choice.series, library.name, choice.onlyEmpty, choice.withBooks, choice.withCovers)
            },
            enabled = choice.counts != null,
        ) { Text(stringResource(Res.string.find_details_run_start)) }
    }
}

// ---------------------------------------------------------------- review (board 15)

private enum class Tab { GOOD, MAYBE, NONE }

private var shownTab by mutableStateOf(Tab.GOOD)

/** Until a tab is picked by hand, the list shows the first one with something in it (Good, else Maybe, else None). */
private var tabPicked by mutableStateOf(false)

@Composable
private fun ReviewContent(vm: FindDetailsRunViewModel) {
    val state by vm.state.collectAsState()
    val s = state ?: return
    val waiting by vm.waiting.collectAsState()
    val saving by vm.saving.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SavingNote(saving)
        Text(
            stringResource(Res.string.find_details_run_progress, s.done, s.items.size),
            fontWeight = FontWeight.Medium,
        )
        LinearProgressIndicator(
            progress = { if (s.items.isEmpty()) 1f else s.done.toFloat() / s.items.size },
            modifier = Modifier.fillMaxWidth(),
        )
        waiting?.let { WaitLine(it) }
        if (s.paused) Text(stringResource(Res.string.find_details_run_paused), color = MaterialTheme.colorScheme.error)
        val good = s.items.filter { it.outcome == FindDetailsRun.Outcome.GOOD }
        val maybe = s.items.filter { it.outcome == FindDetailsRun.Outcome.MAYBE }
        val none = s.items.filter {
            it.outcome == FindDetailsRun.Outcome.NONE || it.outcome == FindDetailsRun.Outcome.FAILED
        }
        if (!tabPicked) shownTab = when {
            good.isNotEmpty() || (maybe.isEmpty() && none.isEmpty()) -> Tab.GOOD
            maybe.isNotEmpty() -> Tab.MAYBE
            else -> Tab.NONE
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(shownTab == Tab.GOOD, { shownTab = Tab.GOOD; tabPicked = true },
                { Text(stringResource(Res.string.find_details_run_good, good.size)) })
            FilterChip(shownTab == Tab.MAYBE, { shownTab = Tab.MAYBE; tabPicked = true },
                { Text(stringResource(Res.string.find_details_run_maybe, maybe.size)) })
            FilterChip(shownTab == Tab.NONE, { shownTab = Tab.NONE; tabPicked = true },
                { Text(stringResource(Res.string.find_details_run_none, none.size)) })
        }
        val shown = when (shownTab) {
            Tab.GOOD -> good
            Tab.MAYBE -> maybe
            Tab.NONE -> none
        }
        if (shown.isEmpty()) {
            Text(
                stringResource(Res.string.find_details_run_nothing_here),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // a series' own Find details window, opened from its row: pick another match, compare, save or undo there
        var opened by remember { mutableStateOf<snd.komelia.komga.api.model.KomeliaSeries?>(null) }
        val scope = rememberCoroutineScope()
        var openFailed by remember { mutableStateOf<String?>(null) }
        opened?.let { series ->
            FindDetailsSheet(series, onDismiss = {
                opened = null
                vm.run.recheck(series.id.value)
            })
        }
        shown.forEach { item ->
            HorizontalDivider()
            RunRow(
                item,
                onTick = { vm.run.tick(item.seriesId, it) },
                onOpen = {
                    scope.launch {
                        val series = vm.series(item.seriesId)
                        openFailed = if (series == null) item.seriesId else null
                        opened = series
                    }
                },
                openFailed = openFailed == item.seriesId,
            )
        }
    }
}

@Composable
private fun RunRow(item: FindDetailsRun.Item, onTick: (Boolean) -> Unit, onOpen: () -> Unit, openFailed: Boolean) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = item.ticked, onCheckedChange = onTick, enabled = item.match != null)
        Column(
            Modifier.weight(1f).padding(top = 10.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(item.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val m = item.match
            when {
                m != null -> Text(
                    "→ " + listOfNotNull(
                        m.title, m.startYear?.toString(), m.publisher,
                        runCatching { snd.komelia.finder.FinderSource.valueOf(m.source).displayName }.getOrNull(),
                    ).joinToString(" · "),
                    style = small, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                item.outcome == FindDetailsRun.Outcome.FAILED ->
                    Text(stringResource(Res.string.find_details_run_failed_row), style = small, color = muted)
                else -> Text(stringResource(Res.string.find_details_run_none_row), style = small, color = muted)
            }
            // an event or saga: its books are several entries, found one by one from the series' own window
            if (item.severalEntries) {
                Text(stringResource(Res.string.find_details_run_several_entries), style = small, color = muted)
            }
            // not while it's still waiting its turn: its window would look it up a second time meanwhile
            if (item.outcome != FindDetailsRun.Outcome.WAITING) Text(
                stringResource(Res.string.find_details_run_open_series),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onOpen).padding(vertical = 4.dp),
            )
            if (openFailed) {
                Text(
                    stringResource(Res.string.find_details_run_open_failed),
                    style = small,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun WaitLine(wait: Duration) {
    val s = wait.inWholeSeconds.coerceAtLeast(0)
    Text(
        stringResource(
            Res.string.find_details_run_waiting,
            "${s / SECONDS_PER_MINUTE}:${(s % SECONDS_PER_MINUTE).toString().padStart(2, '0')}",
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun SavingNote(saving: FindDetailsRunViewModel.Saving) {
    when (saving) {
        is FindDetailsRunViewModel.Saving.Saved -> {
            val series = pluralStringResource(Res.plurals.series_count, saving.saved, saving.saved)
            val books = pluralStringResource(Res.plurals.local_libraries_book_count, saving.books, saving.books)
            val saved = stringResource(Res.string.find_details_run_saved, series, books)
            InfoNote(
                if (saving.skipped == 0) saved
                else "$saved " +
                    pluralStringResource(Res.plurals.find_details_run_skipped, saving.skipped, saving.skipped),
            )
            if (saving.coversMissed > 0) {
                Text(
                    pluralStringResource(
                        Res.plurals.find_details_run_covers_missed, saving.coversMissed, saving.coversMissed,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (saving.keptInApp) {
                Text(
                    stringResource(Res.string.find_details_undo_komga_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is FindDetailsRunViewModel.Saving.Undone -> {
            val series = pluralStringResource(Res.plurals.series_count, saving.count, saving.count)
            InfoNote(
                if (saving.skipped == 0) stringResource(Res.string.find_details_run_undone, series)
                else pluralStringResource(
                    Res.plurals.find_details_run_undone_skipped, saving.skipped, series, saving.skipped,
                ),
            )
        }
        else -> {}
    }
}

@Composable
private fun ReviewButtons(vm: FindDetailsRunViewModel, onDismiss: () -> Unit) {
    val state by vm.state.collectAsState()
    val saving by vm.saving.collectAsState()
    val s = state ?: return
    val working = saving as? FindDetailsRunViewModel.Saving.Working
    working?.let {
        Text(
            stringResource(Res.string.find_details_run_saving, it.done + 1, it.total),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
        )
    }
    if (saving is FindDetailsRunViewModel.Saving.Idle) {
        Text(
            stringResource(Res.string.find_details_run_save_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Text(
            stringResource(Res.string.find_details_run_start_over),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(enabled = working == null) { vm.run.discard() }.padding(8.dp),
        )
        Row(Modifier.weight(1f)) {}
        if (!s.finished) {
            TextButton(onClick = { if (s.paused) vm.run.resume() else vm.run.pause() }) {
                Text(
                    stringResource(
                        if (s.paused) Res.string.find_details_run_resume else Res.string.find_details_run_pause,
                    ),
                )
            }
        }
        if (s.saved.isNotEmpty()) {
            TextButton(onClick = vm::undo, enabled = working == null) {
                Text(stringResource(Res.string.find_details_undo))
            }
        }
        val count = s.items.count { it.ticked && it.match != null }
        if (saving is FindDetailsRunViewModel.Saving.Undone) {
            // after Undo: Done, not a Save that would write back what was just put back
            TextButton(onClick = vm::lookAgain) { Text(stringResource(Res.string.find_details_look_again)) }
            Button(onClick = onDismiss) { Text(stringResource(Res.string.find_details_done)) }
        } else if (saving is FindDetailsRunViewModel.Saving.Saved) {
            Button(onClick = onDismiss) { Text(stringResource(Res.string.find_details_done)) }
        } else {
            Button(onClick = vm::save, enabled = count > 0 && working == null) {
                Text(stringResource(Res.string.find_details_run_save, count))
            }
        }
    }
}

private const val SECONDS_PER_MINUTE = 60
private const val MINUTES_PER_HOUR = 60
