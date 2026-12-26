// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.common.components.SteadyRow
import snd.komelia.ui.common.components.SteadyItem
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_split_by_letter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.rememberExpandedSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_clear_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_clear_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_filters
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_filters_reset_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_remove_filter
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_no_results
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.common.components.DropdownSingleChoiceItem
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.theme.pillShape

/** One applied filter value, shown as a removable chip under Browse's header. */
data class AppliedFilter(val label: String, val onRemove: () -> Unit)

/** One sort choice for the Sort chip. */
data class SortChoice(val label: String, val selected: Boolean, val onSelect: () -> Unit)

/**
 * Browse's search box: always visible on tablets and desktop, behind a magnifier on phones. Waits a moment
 * after typing before searching. [term] is the applied search; typing shows at once.
 */
@Composable
fun BrowseSearchField(
    term: String,
    onTermChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
) {
    var text by remember { mutableStateOf(term) }
    // an outside change (Series <-> Books, a cleared search) replaces what's typed
    LaunchedEffect(term) { if (term != text.trim()) text = term }
    LaunchedEffect(text) {
        if (text.trim() == term) return@LaunchedEffect
        delay(300)
        onTermChange(text.trim())
    }
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme

    BasicTextField(
        value = text,
        onValueChange = { text = it },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            onTermChange(text.trim())
            focusManager.clearFocus()
        }),
        modifier = modifier.heightIn(min = 40.dp).focusRequester(focusRequester),
        decorationBox = { field ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(40.dp)
                    .background(colors.surfaceContainerLowest, pillShape())
                    .border(1.dp, colors.outlineVariant, pillShape())
                    .padding(start = 12.dp, end = 4.dp),
            ) {
                Icon(Icons.Default.Search, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    field()
                }
                if (text.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clickable(role = Role.Button) {
                                text = ""
                                onTermChange("")
                            }
                            .cursorForHand(),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(Res.string.browse_clear_search),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else Spacer(Modifier.width(8.dp))
            }
        },
    )
}

/** The magnifier that opens the search row on phones; tinted while a search is open or applied. */
@Composable
fun BrowseSearchIconButton(active: Boolean, onClick: () -> Unit) {
    ToolbarIconButton(active = active, onClick = onClick) {
        Icon(Icons.Default.Search, contentDescription = stringResource(Res.string.browse_search))
    }
}

/** "Filters", in the same tonal style as Home's Customize, with the number of filters applied. */
@Composable
fun FiltersButton(count: Int, onClick: () -> Unit, iconOnly: Boolean = false) {
    if (iconOnly) {
        Box {
            ToolbarIconButton(active = count > 0, onClick = onClick) {
                Icon(Icons.Default.Tune, contentDescription = stringResource(Res.string.browse_filters))
            }
            if (count > 0) CountBadge(count, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
        }
        return
    }
    FilledTonalButton(onClick = onClick, modifier = Modifier.height(40.dp).cursorForHand()) {
        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.browse_filters))
        if (count > 0) {
            Spacer(Modifier.width(8.dp))
            CountBadge(count)
        }
    }
}

@Composable
private fun ToolbarIconButton(active: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .background(if (active) colors.secondaryContainer else colors.surfaceContainerHigh, pillShape())
            .clickable(role = Role.Button, onClick = onClick)
            .cursorForHand(),
    ) { icon() }
}

@Composable
private fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 18.dp)
            .widthIn(min = 18.dp)
            .background(MaterialTheme.colorScheme.primary, pillShape())
            .padding(horizontal = 5.dp),
    ) {
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/**
 * The row under Browse's header: how many results, the Sort chip, one removable chip per applied filter
 * and "Clear all" when there are two or more.
 */
@Composable
fun BrowseFilterChipsRow(
    countLabel: String?,
    sortChoices: List<SortChoice>,
    applied: List<AppliedFilter>,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    /** Nothing matches the search and filters: say so under the chips instead of leaving the page blank. */
    noResults: Boolean = false,
    /** "Split by letter" (null: not offered, i.e. the A-Z strip isn't showing). */
    split: Boolean? = null,
    onSplitChange: (Boolean) -> Unit = {},
) {
    Column(modifier) {
        ChipsRow(countLabel, sortChoices, applied, onClearAll, split, onSplitChange)
        if (noResults) {
            Text(
                stringResource(Res.string.browse_no_results),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun ChipsRow(
    countLabel: String?,
    sortChoices: List<SortChoice>,
    applied: List<AppliedFilter>,
    onClearAll: () -> Unit,
    split: Boolean?,
    onSplitChange: (Boolean) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val colors = MaterialTheme.colorScheme
        // always there, so always in one row; the filters in use follow, on as many rows as they need
        val always = listOfNotNull(
            countLabel?.let { SteadyItem { CountChip(it) } },
            if (sortChoices.isEmpty()) null else SteadyItem { SortChip(sortChoices) },
            split?.let { on ->
                SteadyItem(short = { SplitChip(on, onSplitChange, isShort = true) }) { SplitChip(on, onSplitChange) }
            },
        )
        if (always.isNotEmpty()) SteadyRow(always, gap = 6.dp)
        applied.forEach { filter -> AppliedFilterChip(filter) }
        if (applied.size > 1) {
            TextButton(onClick = onClearAll, modifier = Modifier.height(32.dp).cursorForHand()) {
                Text(stringResource(Res.string.browse_clear_all), fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CountChip(label: String) {
    val colors = MaterialTheme.colorScheme
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .border(1.dp, colors.outlineVariant, pillShape())
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

/** An applied filter as a filled chip with an ×; a tap removes it. Also on Collections and Read lists (a group). */
@Composable
fun AppliedFilterChip(filter: AppliedFilter) {
    val colors = MaterialTheme.colorScheme
    val remove = stringResource(Res.string.browse_remove_filter, filter.label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(colors.secondaryContainer, pillShape())
            .clickable(role = Role.Button, onClickLabel = remove, onClick = filter.onRemove)
            .cursorForHand()
            .padding(start = 11.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Text(
            filter.label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.Close, null, tint = colors.onSecondaryContainer, modifier = Modifier.size(16.dp))
    }
}

/**
 * "Split by letter": an outlined chip, filled with a tick while on. The tick's room is there while off too, shared out
 * on both sides of the text: a chip that grew moved to a row of its own on a phone. [isShort]: its icon alone, where
 * there is no room for the words.
 */
@Composable
private fun SplitChip(split: Boolean, onSplitChange: (Boolean) -> Unit, isShort: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val tickRoom = 20.dp
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(
                if (split) Modifier.background(colors.secondaryContainer, pillShape())
                else Modifier.border(1.dp, colors.outlineVariant, pillShape())
            )
            .clip(pillShape())
            .toggleable(value = split, role = Role.Switch, onValueChange = onSplitChange)
            .cursorForHand()
            .padding(horizontal = if (split || isShort) 11.dp else 11.dp + tickRoom / 2, vertical = 6.dp),
    ) {
        val label = stringResource(Res.string.browse_split_by_letter)
        if (isShort) {
            val tint = if (split) colors.onSecondaryContainer else colors.onSurfaceVariant
            Icon(Icons.Default.SortByAlpha, label, tint = tint, modifier = Modifier.size(20.dp))
            return@Row
        }
        if (split) {
            Icon(Icons.Default.Check, null, tint = colors.onSecondaryContainer, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(tickRoom - 16.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (split) colors.onSecondaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SortChip(choices: List<SortChoice>) {
    if (choices.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(colors.surfaceContainerLowest, pillShape())
                .border(1.dp, colors.outlineVariant, pillShape())
                .clickable(role = Role.DropdownList) { open = true }
                .cursorForHand()
                .padding(start = 11.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Text(
                choices.firstOrNull { it.selected }?.label ?: choices.first().label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Default.ArrowDropDown, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = MaterialTheme.shapes.large,
            containerColor = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            choices.forEach { choice ->
                DropdownSingleChoiceItem(
                    label = choice.label,
                    selected = choice.selected,
                    onClick = {
                        open = false
                        choice.onSelect()
                    },
                )
            }
        }
    }
}

/**
 * The Filters sheet: a heading with "Reset all (N)" while [appliedCount] filters are on, the filter fields
 * ([content], given the width each field should take), then a button that closes the sheet and says how many
 * results there are. Centred and narrower on wide screens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseFiltersSheet(
    resultLabel: String,
    appliedCount: Int,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable (fieldWidth: Dp) -> Unit,
) {
    val sheetState = rememberExpandedSheetState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 600.dp,
    ) {
        Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 40.dp),
            ) {
                Text(
                    stringResource(Res.string.browse_filters),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (appliedCount > 0) {
                    TextButton(onClick = onReset, modifier = Modifier.cursorForHand()) {
                        Text(stringResource(Res.string.browse_filters_reset_all, appliedCount))
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                // two fields side by side when there's room, otherwise one per row
                val fieldWidth = if (maxWidth >= 480.dp) (maxWidth - 10.dp) / 2 else maxWidth
                content(fieldWidth)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp),
            ) {
                Button(onClick = onDismiss, modifier = Modifier.cursorForHand()) { Text(resultLabel) }
            }
        }
    }
}
