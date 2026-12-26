// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.ui.common.components.ChipText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.rememberExpandedSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_continue_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_always_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_edit_filters
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_reorder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_edit_done
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import snd.komelia.homefilters.BooksHomeScreenFilter
import snd.komelia.homefilters.HomeScreenFilter
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.platform.cursorForMove

/**
 * Customize Home: each filter is a shelf you can turn off (kept, just not shown or loaded) or drag into a new order.
 * Continue reading stays on top. Closing the sheet any way saves; the full filter editor is one button away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeCustomizeSheet(
    filters: List<HomeScreenFilter>,
    onDone: (List<HomeScreenFilter>) -> Unit,
    onEditFilters: () -> Unit,
) {
    val rows = remember(filters) {
        mutableStateListOf<HomeScreenFilter>().apply { addAll(filters.sortedBy { it.order }) }
    }
    val sheetState = rememberExpandedSheetState()
    val listState = rememberLazyListState()
    // keys are the filters' saved order numbers, unique and stable while the sheet is open
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val fromIndex = rows.indexOfFirst { it.order == from.key }
        val toIndex = rows.indexOfFirst { it.order == to.key }
        if (fromIndex >= 0 && toIndex >= 0) rows.add(toIndex, rows.removeAt(fromIndex))
    }

    ModalBottomSheet(onDismissRequest = { onDone(rows.toList()) }, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            // all of it scrolls but the buttons: on a low screen, or with long words, they were below its edge
            LazyColumn(state = listState, modifier = Modifier.weight(1f, fill = false)) {
                item {
                    Text(
                        stringResource(Res.string.home_customize_title),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(Res.string.home_customize_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                }
                item {
                    // Continue reading: fixed, always first
                    ShelfRow(
                        title = stringResource(Res.string.home_continue_reading),
                        caption = stringResource(Res.string.home_customize_always_on),
                        checked = true,
                        onCheckedChange = null,
                        handle = null,
                    )
                }
                items(rows, key = { it.order }) { filter ->
                    ReorderableItem(reorderState, key = filter.order) { isDragging ->
                        Surface(tonalElevation = if (isDragging) 4.dp else 0.dp) {
                            ShelfRow(
                                title = shelfName(filter.label),
                                caption = stringResource(
                                    if (filter is BooksHomeScreenFilter) Res.string.home_customize_books
                                    else Res.string.home_customize_series
                                ),
                                checked = !filter.hidden,
                                onCheckedChange = { on ->
                                    val index = rows.indexOfFirst { it.order == filter.order }
                                    if (index >= 0) rows[index] = filter.withHidden(!on)
                                },
                                handle = Modifier.draggableHandle().cursorForMove(),
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(
                        onClick = {
                            onDone(rows.toList())
                            onEditFilters()
                        },
                        modifier = Modifier.cursorForHand(),
                    ) { ChipText(stringResource(Res.string.home_customize_edit_filters)) }
                }
                Button(onClick = { onDone(rows.toList()) }, modifier = Modifier.cursorForHand()) {
                    ChipText(stringResource(Res.string.home_filter_edit_done))
                }
            }
        }
    }
}

@Composable
private fun ShelfRow(
    title: String,
    caption: String,
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    handle: Modifier?,
) {
    Column {
        HorizontalDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            if (handle != null) {
                Icon(
                    Icons.Filled.DragHandle,
                    contentDescription = stringResource(Res.string.home_customize_reorder),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = handle.padding(4.dp).size(24.dp),
                )
            } else {
                Spacer(Modifier.width(32.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = onCheckedChange != null,
                modifier = Modifier.cursorForHand(),
            )
        }
    }
}
