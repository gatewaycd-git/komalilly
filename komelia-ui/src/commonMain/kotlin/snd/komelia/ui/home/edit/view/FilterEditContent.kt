// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home.edit.view

import snd.komelia.ui.common.components.MouseRow
import snd.komelia.ui.common.components.ChipText
import snd.komelia.ui.common.components.SteadyItem
import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.strings.text
import snd.komelia.ui.strings.namedEntry
import snd.komelia.ui.strings.namedEntries
import snd.komelia.ui.home.shelfName
import snd.komelia.ui.common.cards.screenCardWidth
import snd.komelia.ui.theme.cornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenuItem
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType.Companion.PrimaryNotEditable
import androidx.compose.material3.ExposedDropdownMenuBox
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_add_filter
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_delete
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_delete_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_edit_done
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_label
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_turned_off
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_reset_to_default
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_reset_to_default_confirm
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.cards.SeriesImageCard
import snd.komelia.ui.common.components.DropdownChoiceMenu
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.home.edit.BookCustomFilterState
import snd.komelia.ui.home.edit.BookFilterEditState
import snd.komelia.ui.home.edit.BookOnDeckFilterState
import snd.komelia.ui.home.edit.FilterEditState
import snd.komelia.ui.home.edit.FilterEditViewModel
import snd.komelia.ui.home.edit.SeriesCustomFilterState
import snd.komelia.ui.home.edit.SeriesFilterEditState
import snd.komelia.ui.home.edit.SeriesRecentlyAddedFilterState
import snd.komelia.ui.home.edit.SeriesRecentlyUpdatedFilterState
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.platform.cursorForMove

@Composable
fun FilterEditContent(
    filters: List<FilterEditState>,
    onFilterMove: (Int, Int) -> Unit,
    onEditEnd: () -> Unit,
    onFilterAdd: (FilterEditViewModel.FilterType) -> Unit,
    onFilterRemove: (FilterEditState) -> Unit,
    onFiltersReset: () -> Unit,
) {
    Column {
        Toolbar(onEditEnd, onFiltersReset)
        EditContent(
            filters = filters,
            onFilterAdd = onFilterAdd,
            onFilterRemove = onFilterRemove,
            onFilterMove = onFilterMove,
        )
    }
}

@Composable
private fun Toolbar(
    onEditEnd: () -> Unit,
    onReset: () -> Unit,
) {
    var showResetDialog by remember { mutableStateOf(false) }
    val resetLabel = stringResource(Res.string.home_filter_reset_to_default)
    SteadyRow(
        items = listOf(
            SteadyItem { EditingChip() },
            SteadyItem {
                ElevatedButton(onClick = onEditEnd, modifier = Modifier.cursorForHand()) {
                    ChipText(stringResource(Res.string.home_filter_edit_done), Modifier.weight(1f, fill = false))
                    Icon(Icons.Default.Check, null)
                }
            },
            SteadyItem(
                short = {
                    ElevatedButton(onClick = { showResetDialog = true }, modifier = Modifier.cursorForHand()) {
                        Icon(Icons.Default.Restore, resetLabel)
                    }
                },
            ) {
                ElevatedButton(onClick = { showResetDialog = true }, modifier = Modifier.cursorForHand()) {
                    ChipText(resetLabel, Modifier.weight(1f, fill = false))
                    Icon(Icons.Default.Restore, null)
                }
            },
        ),
        gap = 5.dp,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    if (showResetDialog) {
        ConfirmationDialog(
            body = stringResource(Res.string.home_filter_reset_to_default_confirm),
            onDialogConfirm = onReset,
            onDialogDismiss = { showResetDialog = false }
        )
    }
}

/** The shelves are being changed: the look of the chip that opened this, switched on. */
@Composable
private fun EditingChip() = FilterChip(
    onClick = {},
    selected = true,
    label = { Icon(Icons.Default.Tune, null) },
    colors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
    ),
    border = null,
)

@Composable
private fun EditContent(
    filters: List<FilterEditState>,
    onFilterAdd: (FilterEditViewModel.FilterType) -> Unit,
    onFilterRemove: (FilterEditState) -> Unit,
    onFilterMove: (Int, Int) -> Unit,
) {
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        onFilterMove(from.index, to.index)
    }

    LazyColumn(
        state = lazyListState,
        contentPadding = PaddingValues(bottom = 50.dp),
        modifier = Modifier.imePadding()
    ) {
        items(filters, key = { it.hashCode() }) { data ->
            ReorderableItem(reorderableLazyListState, key = data.hashCode()) { isDragging ->
                FilterContent(
                    filterState = data,
                    isDragging = isDragging,
                    onFilterRemove = { onFilterRemove(data) }
                )
            }
        }
        item {
            AddConditionButton(onFilterAdd, modifier = Modifier.padding(start = 15.dp).animateItem())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddConditionButton(
    onConditionAdd: (FilterEditViewModel.FilterType) -> Unit,
    modifier: Modifier = Modifier
) {
    var dropDownExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = dropDownExpanded,
        onExpandedChange = { dropDownExpanded = it },
        modifier = modifier
    ) {
        FilledTonalButton(
            onClick = { dropDownExpanded = true },
            modifier = Modifier
                .cursorForHand()
                .menuAnchor(PrimaryNotEditable)
        ) {
            Text(stringResource(Res.string.home_filter_add_filter))
        }

        ExposedDropdownMenu(
            expanded = dropDownExpanded,
            onDismissRequest = { dropDownExpanded = false },
            modifier = Modifier.widthIn(min = 200.dp)
        ) {
            FilterEditViewModel.FilterType.entries.forEach {
                DropdownMenuItem(
                    text = { Text(stringResource(it.text)) },
                    onClick = {
                        dropDownExpanded = false
                        onConditionAdd(it)
                    },
                    modifier = Modifier.cursorForHand()
                )
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.FilterContent(
    filterState: FilterEditState,
    isDragging: Boolean,
    onFilterRemove: () -> Unit,
) {
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    val label = shelfName(filterState.label.collectAsState().value)
    var labelText by remember { mutableStateOf(label) }
    Column(
        modifier = Modifier
            .padding(vertical = 5.dp)
            .clip(cornerShape(10.dp))
            .background(
                if (isDragging) MaterialTheme.colorScheme.surfaceBright
                else MaterialTheme.colorScheme.surface
            )
            .then(
                if (isDragging) Modifier.border(
                    4.dp,
                    MaterialTheme.colorScheme.secondary,
                    cornerShape(10.dp)
                )
                else Modifier
            )
    ) {
        HorizontalDivider()
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()

        ) {
            val platform = LocalPlatform.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 46.dp).then(
                    if (platform != MOBILE) Modifier.draggableHandle().cursorForMove()
                    else Modifier
                )
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 15.dp).size(32.dp)
                        .then(if (platform == MOBILE) Modifier.draggableHandle() else Modifier)
                )
                if (showEdit) {
                    OutlinedTextField(
                        value = labelText,
                        label = { Text(stringResource(Res.string.home_filter_label)) },
                        onValueChange = {
                            labelText = it
                            filterState.label.value = it
                        },
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                } else {
                    Column(Modifier.padding(horizontal = 14.dp).widthIn(min = 280.dp)) {
                        Text(text = label, style = MaterialTheme.typography.titleLarge)
                        // fork: listed too since 24 Dec, so that they are kept; not on Home, so it says why
                        if (filterState.hidden) Text(
                            text = stringResource(Res.string.home_filter_turned_off),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            ElevatedButton(
                onClick = { showEdit = !showEdit },
                modifier = Modifier.cursorForHand()
            ) {
                Text(stringResource(Res.string.home_filter_edit))
                Icon(
                    imageVector = if (showEdit) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                    contentDescription = null,
                )
            }

            ElevatedButton(
                onClick = {
                    showDeleteConfirmation = true
                },
                modifier = Modifier.cursorForHand()
            ) {
                Text(stringResource(Res.string.home_filter_delete))
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                )
            }
        }


        AnimatedVisibility(showEdit, modifier = Modifier.padding(5.dp)) {
            when (filterState) {
                is BookFilterEditState -> BookFilterEditContent(filterState)
                is SeriesFilterEditState -> SeriesFilterEditContent(filterState)
            }
        }
    }

    if (showDeleteConfirmation) {
        ConfirmationDialog(
            body = stringResource(Res.string.home_filter_delete_confirm, label),
            onDialogConfirm = onFilterRemove,
            onDialogDismiss = { showDeleteConfirmation = false })
    }
}

@Composable
private fun BookFilterEditContent(state: BookFilterEditState) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val filter = state.filter.collectAsState().value
        val type = state.type.collectAsState().value
        DropdownChoiceMenu(
            selectedOption = type.namedEntry { it.text },
            options = BookFilterEditState.FilterType.entries.namedEntries { it.text },
            onOptionChange = { state.onTypeChange(it.value) },
        )

        when (filter) {
            is BookCustomFilterState -> BookConditionContent(filter)
            is BookOnDeckFilterState -> PageSizeSettingsContent(
                pageSize = filter.pageSize.collectAsState().value,
                onPageSizeChange = filter::onPageSizeChange
            )
        }

        val books = state.books.collectAsState().value
        val cardWidth = screenCardWidth(state.cardWidth.collectAsState().value)
        val row = rememberLazyListState()
        MouseRow(row) {
            LazyRow(
                state = row,
                contentPadding = PaddingValues(15.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                items(books) {
                    BookImageCard(book = it, modifier = Modifier.width(cardWidth))
                }
            }
        }
    }
}

@Composable
private fun SeriesFilterEditContent(state: SeriesFilterEditState) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val filter = state.filter.collectAsState().value
        val type = state.type.collectAsState().value
        DropdownChoiceMenu(
            selectedOption = type.namedEntry { it.text },
            options = SeriesFilterEditState.FilterType.entries.namedEntries { it.text },
            onOptionChange = { state.onTypeChange(it.value) },
        )

        when (filter) {
            is SeriesCustomFilterState -> SeriesConditionContent(filter)
            is SeriesRecentlyAddedFilterState -> PageSizeSettingsContent(
                pageSize = filter.pageSize.collectAsState().value,
                onPageSizeChange = filter::onPageSizeChange
            )

            is SeriesRecentlyUpdatedFilterState -> PageSizeSettingsContent(
                pageSize = filter.pageSize.collectAsState().value,
                onPageSizeChange = filter::onPageSizeChange
            )
        }

        val books = state.series.collectAsState().value
        val cardWidth = screenCardWidth(state.cardWidth.collectAsState().value)
        val row = rememberLazyListState()
        MouseRow(row) {
            LazyRow(
                state = row,
                contentPadding = PaddingValues(15.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                items(books) {
                    SeriesImageCard(series = it, modifier = Modifier.width(cardWidth))
                }
            }
        }
    }
}
