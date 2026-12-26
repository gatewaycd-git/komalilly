// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_other_options
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_done
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_clear
import androidx.compose.foundation.background
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import snd.komelia.ui.theme.cornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BasicTooltipBox
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberBasicTooltipState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType.Companion.PrimaryNotEditable
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_and_exclude
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_any_value
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_exclude
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_exclusion_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_include
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_inclusion_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_genre_label
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_reset
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_search
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_show_less
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_show_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.filter_tags_tags_label
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.series.SeriesFilterState.TagExclusionMode
import snd.komelia.ui.series.SeriesFilterState.TagInclusionMode
import snd.komelia.ui.strings.AppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownChoiceMenu(
    selectedOption: LabeledEntry<T>?,
    options: List<LabeledEntry<T>>,
    onOptionChange: (LabeledEntry<T>) -> Unit,
    inputFieldModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    inputFieldColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentPadding: PaddingValues = PaddingValues(10.dp)
) {
    var isExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        modifier = modifier,
        expanded = isExpanded,
        onExpandedChange = { isExpanded = it },
    ) {
        InputField(
            value = selectedOption?.label ?: "",
            modifier = Modifier
                .menuAnchor(PrimaryNotEditable)
                .then(inputFieldModifier),
            label = label,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isExpanded) },
            color = inputFieldColor,
            contentPadding = contentPadding
        )

        val scrollState = rememberScrollState()
        ExposedDropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            scrollState = scrollState,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.scrollbar(scrollState, Orientation.Vertical)
        ) {

            options.forEach {
                DropdownSingleChoiceItem(
                    label = it.label,
                    selected = it.value == selectedOption?.value,
                    onClick = {
                        onOptionChange(it)
                        isExpanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownMultiChoiceMenu(
    selectedOptions: List<LabeledEntry<T>>,
    options: List<LabeledEntry<T>>,
    onOptionSelect: (LabeledEntry<T>) -> Unit,
    inputFieldModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: String? = null,
    inputFieldColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentPadding: PaddingValues = PaddingValues(10.dp)
) {
    var isExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        modifier = modifier,
        expanded = isExpanded,
        onExpandedChange = { isExpanded = it },
    ) {
        InputField(
            value = placeholder ?: stringResource(Res.string.filter_any_value),
            isPlaceholder = selectedOptions.isEmpty(),
            chips = chipsFor(selectedOptions.map { it.label }),
            modifier = Modifier
                .menuAnchor(PrimaryNotEditable)
                .then(inputFieldModifier),
            label = label,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isExpanded) },
            color = inputFieldColor,
            contentPadding = contentPadding
        )

        val scrollState = rememberScrollState()
        ExposedDropdownMenu(
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false },
            scrollState = scrollState,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.scrollbar(scrollState, Orientation.Vertical)
        ) {

            options.forEach { option ->
                val isSelected = selectedOptions.any { it.value == option.value }
                DropdownMultiChoiceItem(
                    option = option,
                    onOptionSelect = onOptionSelect,
                    selected = isSelected
                )
            }
            MenuFooter(
                onClear = if (selectedOptions.isNotEmpty()) {
                    { selectedOptions.toList().forEach(onOptionSelect) }
                } else null,
                onDone = { isExpanded = false },
            )
        }
    }
}

internal val filterFieldPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)

/** A choice shown inside a closed dropdown field; [excluded] ones (tags left out) are struck through in red. */
private data class FieldChip(val label: String, val excluded: Boolean = false)

private const val MAX_FIELD_CHIPS = 2

/**
 * The closed dropdown field: rounded (follows the Corners setting), outlined, with its label on top. Several
 * choices show as small chips with "+N" for the rest; a field with something chosen gets the accent outline.
 */
@Composable
private fun InputField(
    value: String,
    modifier: Modifier,
    label: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit),
    color: Color,
    contentPadding: PaddingValues = PaddingValues(10.dp),
    chips: List<FieldChip> = emptyList(),
    isPlaceholder: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.medium
    val active = chips.isNotEmpty()
    Surface(
        shape = shape,
        color = color,
        border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .clip(shape)
            .cursorForHand()
            .indication(interactionSource, LocalIndication.current)
            .hoverable(interactionSource)
            .then(modifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f, fill = false).padding(contentPadding),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CompositionLocalProvider(
                    LocalTextStyle provides MaterialTheme.typography.labelMedium,
                    LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    label?.let { it() }
                }
                if (chips.isNotEmpty()) FieldChips(chips)
                else Text(
                    value,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isPlaceholder) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                )
            }
            trailingIcon()
        }
    }
}

@Composable
private fun FieldChips(chips: List<FieldChip>) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        chips.take(MAX_FIELD_CHIPS).forEach { chip ->
            Surface(
                shape = cornerShape(12.dp),
                color = if (chip.excluded) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (chip.excluded) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSecondaryContainer,
                border = if (chip.excluded) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = .5f))
                else null,
                modifier = Modifier.widthIn(max = 130.dp),
            ) {
                Text(
                    chip.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        textDecoration = if (chip.excluded) TextDecoration.LineThrough else null
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        if (chips.size > MAX_FIELD_CHIPS) {
            Text(
                "+${chips.size - MAX_FIELD_CHIPS}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/**
 * Choices shown in a field: a run of three or more consecutive whole numbers (release years) becomes one
 * "2019 – 2023" chip; numbers are listed in order.
 */
private fun chipsFor(labels: List<String>): List<FieldChip> {
    val numbers = labels.map { it.toIntOrNull() ?: return labels.map(::FieldChip) }.distinct().sorted()
    val isRun = numbers.size >= 3 && numbers.last() - numbers.first() == numbers.size - 1
    return if (isRun) listOf(FieldChip("${numbers.first()} – ${numbers.last()}"))
    else numbers.map { FieldChip(it.toString()) }
}

/** The bottom of a menu where several things can be picked: Clear (when something is picked) and Done. */
@Composable
private fun MenuFooter(onClear: (() -> Unit)?, onDone: () -> Unit) {
    HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = { onClear?.invoke() }, enabled = onClear != null, modifier = Modifier.cursorForHand()) {
            Text(stringResource(Res.string.filter_clear))
        }
        TextButton(onClick = onDone, modifier = Modifier.cursorForHand()) {
            Text(stringResource(Res.string.filter_done), fontWeight = FontWeight.Medium)
        }
    }
}

/** A row of a one-choice menu: the current choice is highlighted, in bold, with a tick. */
@Composable
internal fun DropdownSingleChoiceItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontWeight = if (selected) FontWeight.Medium else null) },
        onClick = onClick,
        modifier = Modifier.choiceRow(selected),
        trailingIcon = if (selected) {
            { Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) }
        } else null,
    )
}

/** Rounded highlight behind a chosen menu row, inset from the menu's edges. */
@Composable
private fun Modifier.choiceRow(selected: Boolean): Modifier = this
    .padding(horizontal = 6.dp)
    .clip(MaterialTheme.shapes.medium)
    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
    .cursorForHand()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownChoiceMenuWithSearch(
    selectedOptions: List<LabeledEntry<T>>,
    options: List<LabeledEntry<T>>,
    onOptionSelect: (LabeledEntry<T>) -> Unit,
    onSearch: suspend (String) -> Unit,
    textFieldModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: String? = null,
    inputFieldColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(10.dp)
) {
    var searchText by remember { mutableStateOf("") }
    LaunchedEffect(searchText) {
        delay(200)
        onSearch(searchText)
    }
    var isExpanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        modifier = modifier,
        expanded = isExpanded,
        onExpandedChange = { isExpanded = it },
    ) {
        InputField(
            value = placeholder ?: stringResource(Res.string.filter_any_value),
            isPlaceholder = selectedOptions.isEmpty(),
            chips = chipsFor(selectedOptions.map { it.label }),
            modifier = Modifier
                .menuAnchor(PrimaryNotEditable)
                .then(textFieldModifier),
            label = label,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isExpanded) },
            color = inputFieldColor,
            contentPadding = contentPadding
        )

        val scrollState = rememberScrollState()
        DropdownMenu(
            modifier = modifier.scrollbar(scrollState, Orientation.Vertical),
            scrollState = scrollState,
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            expanded = isExpanded,
            onDismissRequest = { isExpanded = false }
        ) {
            val focusRequester = remember { FocusRequester() }
            NoPaddingTextField(
                text = searchText,
                placeholder = stringResource(Res.string.filter_search),
                onTextChange = { searchText = it },
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .fillMaxWidth()
                    .height(40.dp)
                    .focusRequester(focusRequester),
            )
            LaunchedEffect(Unit) { focusRequester.requestFocus() }

            Column(
                modifier = Modifier.padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                selectedOptions.forEach {
                    NoPaddingChip(
                        containerColor = MaterialTheme.colorScheme.surface,
                        onClick = { onOptionSelect(it) }
                    ) {
                        Icon(Icons.Default.Close, null)
                        Text(it.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (options.isNotEmpty()) {
                HorizontalDivider()
                options.forEach { option ->
                    DropdownMultiChoiceItem(
                        option = option,
                        onOptionSelect = { onOptionSelect(it) },
                        selected = selectedOptions.contains(option)

                    )
                }
            }
            MenuFooter(
                onClear = if (selectedOptions.isNotEmpty()) {
                    { selectedOptions.toList().forEach(onOptionSelect) }
                } else null,
                onDone = { isExpanded = false },
            )
        }
    }
}

@Composable
fun <T> FilterDropdownChoice(
    selectedOption: LabeledEntry<T>,
    options: List<LabeledEntry<T>>,
    onOptionChange: (LabeledEntry<T>) -> Unit,
    label: String?,
    modifier: Modifier
) {
    DropdownChoiceMenu(
        selectedOption = selectedOption,
        options = options,
        onOptionChange = onOptionChange,
        contentPadding = filterFieldPadding,
        label = label?.let { { Text(it) } },
        inputFieldColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
        inputFieldModifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun <T> FilterDropdownMultiChoice(
    selectedOptions: List<LabeledEntry<T>>,
    options: List<LabeledEntry<T>>,
    onOptionSelect: (LabeledEntry<T>) -> Unit,
    label: String? = null,
    placeholder: String? = null,
    modifier: Modifier = Modifier
) {
    DropdownMultiChoiceMenu(
        selectedOptions = selectedOptions,
        options = options,
        onOptionSelect = onOptionSelect,
        contentPadding = filterFieldPadding,
        label = label?.let { { FilterLabelAndCount(label, selectedOptions.size) } },
        placeholder = placeholder,
        inputFieldColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
        inputFieldModifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun <T> FilterDropdownMultiChoiceWithSearch(
    selectedOptions: List<LabeledEntry<T>>,
    options: List<LabeledEntry<T>>,
    onOptionSelect: (LabeledEntry<T>) -> Unit,
    onSearch: suspend (String) -> Unit,
    label: String? = null,
    placeholder: String? = null,
    modifier: Modifier = Modifier
) {
    DropdownChoiceMenuWithSearch(
        selectedOptions = selectedOptions,
        options = options,
        onOptionSelect = onOptionSelect,
        onSearch = onSearch,
        contentPadding = filterFieldPadding,
        label = label?.let { { FilterLabelAndCount(label, selectedOptions.size) } },
        placeholder = placeholder,
        inputFieldColor = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
        textFieldModifier = Modifier.fillMaxWidth()
    )
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TagFiltersDropdownMenu(
    allTags: List<String>,
    includeTags: List<String>,
    excludeTags: List<String>,
    onTagSelect: (String) -> Unit,

    allGenres: List<String> = emptyList(),
    includeGenres: List<String> = emptyList(),
    excludeGenres: List<String> = emptyList(),
    onGenreSelect: (String) -> Unit = {},

    onReset: () -> Unit,

    inclusionMode: TagInclusionMode,
    onInclusionModeChange: (TagInclusionMode) -> Unit,
    exclusionMode: TagExclusionMode,
    onExclusionModeChange: (TagExclusionMode) -> Unit,

    label: String? = null,
    placeholder: String? = null,
    modifier: Modifier = Modifier,
    inputFieldModifier: Modifier = Modifier,
    inputFieldColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(10.dp)
) {
    var isExpanded by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    val anyValueString = stringResource(Res.string.filter_any_value)
    val includeString = stringResource(Res.string.filter_include)
    val excludeString = stringResource(Res.string.filter_exclude)
    val andExcludeString = stringResource(Res.string.filter_and_exclude)
    val inputValue = remember(includeGenres, includeTags, excludeGenres, excludeTags) {
        val include = includeGenres + includeTags
        val exclude = excludeGenres + excludeTags

        val value = buildString {
            if (include.isNotEmpty() && exclude.isNotEmpty()) {
                append("$includeString ")
                append(include.joinToString())
                append(" $andExcludeString ")
                append(exclude.joinToString())
            } else if (include.isNotEmpty()) {
                append("$includeString ")
                append(include.joinToString())
            } else if (exclude.isNotEmpty()) {
                append("$excludeString ")
                append(exclude.joinToString())
            }
        }
        value.ifBlank { placeholder ?: anyValueString }
    }

    BasicTooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            Card(
                border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    text = inputValue,
                    modifier = Modifier.padding(10.dp),
                )
            }
        },
        state = rememberBasicTooltipState(),
    ) {
        ExposedDropdownMenuBox(
            modifier = modifier,
            expanded = isExpanded,
            onExpandedChange = { isExpanded = it },
        ) {
            InputField(
                value = placeholder ?: anyValueString,
                isPlaceholder = includeGenres.isEmpty() && includeTags.isEmpty() &&
                    excludeGenres.isEmpty() && excludeTags.isEmpty(),
                chips = (includeGenres + includeTags).map { FieldChip(it) } +
                    (excludeGenres + excludeTags).map { FieldChip(it, excluded = true) },
                modifier = Modifier
                    .menuAnchor(PrimaryNotEditable)
                    .then(inputFieldModifier),
                label = label?.let {
                    {
                        FilterLabelAndCount(
                            label,
                            includeGenres.size + includeTags.size,
                            excludeGenres.size + excludeTags.size
                        )
                    }
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isExpanded) },
                color = inputFieldColor,
                contentPadding = contentPadding
            )

            DropdownMenu(
                expanded = isExpanded,
                onDismissRequest = { isExpanded = false },
                scrollState = scrollState,
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(min = 400.dp, max = 800.dp)
                    .fillMaxWidth()
                    .scrollbar(scrollState, Orientation.Vertical)
            ) {
                TagFilterDropdownContent(
                    allTags = allTags,
                    includeTags = includeTags,
                    excludeTags = excludeTags,
                    onTagSelect = onTagSelect,
                    allGenres = allGenres,
                    includeGenres = includeGenres,
                    excludeGenres = excludeGenres,
                    onGenreSelect = onGenreSelect,
                    onReset = onReset,
                    inclusionMode = inclusionMode,
                    onInclusionModeChange = onInclusionModeChange,
                    exclusionMode = exclusionMode,
                    onExclusionModeChange = onExclusionModeChange
                )
                MenuFooter(onClear = null, onDone = { isExpanded = false })

            }
        }
    }

}

@Composable
private fun TagFilterDropdownContent(
    allTags: List<String>,
    includeTags: List<String>,
    excludeTags: List<String>,
    onTagSelect: (String) -> Unit,

    allGenres: List<String> = emptyList(),
    includeGenres: List<String> = emptyList(),
    excludeGenres: List<String> = emptyList(),
    onGenreSelect: (String) -> Unit = {},

    onReset: () -> Unit,

    inclusionMode: TagInclusionMode,
    onInclusionModeChange: (TagInclusionMode) -> Unit,
    exclusionMode: TagExclusionMode,
    onExclusionModeChange: (TagExclusionMode) -> Unit,
) {
    var tagsFilter by remember { mutableStateOf("") }
    var filteredGenreOptions by remember { mutableStateOf(allGenres) }
    var filteredTagsOptions by remember { mutableStateOf(allTags) }
    LaunchedEffect(tagsFilter) {
        filteredGenreOptions = allGenres.filter { genre -> genre.contains(tagsFilter) }
        filteredTagsOptions = allTags.filter { tag -> tag.contains(tagsFilter) }
    }

    Column(Modifier.padding(15.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NoPaddingTextField(
                text = tagsFilter,
                placeholder = stringResource(Res.string.filter_tags_search),
                onTextChange = { tagsFilter = it },
                modifier = Modifier.weight(1f).height(40.dp),
            )
            OutlinedButton(
                onClick = {
                    tagsFilter = ""
                    onReset()
                },
                enabled = includeTags.isNotEmpty() || excludeTags.isNotEmpty() || includeGenres.isNotEmpty()
                    || excludeGenres.isNotEmpty(),
                shape = cornerShape(5.dp),
                modifier = Modifier.cursorForHand()
            ) {
                Text(
                    stringResource(Res.string.filter_tags_reset),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        if (allGenres.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.filter_tags_genre_label))
                HorizontalDivider(Modifier.padding(start = 10.dp))
            }
            TagsRow(filteredGenreOptions, includeGenres, excludeGenres, onGenreSelect)
        }

        if (allTags.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.filter_tags_tags_label))
                HorizontalDivider(Modifier.padding(start = 10.dp))
            }
            TagsRow(filteredTagsOptions, includeTags, excludeTags, onTagSelect)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 10.dp)
        ) {
            Text(stringResource(Res.string.filter_tags_other_options))
            HorizontalDivider(Modifier.padding(start = 10.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            val inclusionModeString = stringResource(AppStrings.forInclusionMode(inclusionMode))
            val exclusionModeString = stringResource(AppStrings.forExclusionMode(exclusionMode))
            var inclusionModes by remember { mutableStateOf(emptyList<LabeledEntry<TagInclusionMode>>()) }
            var exclusionModes by remember { mutableStateOf(emptyList<LabeledEntry<TagExclusionMode>>()) }
            LaunchedEffect(Unit) {
                inclusionModes = TagInclusionMode.entries.map {
                    LabeledEntry(it, getString(AppStrings.forInclusionMode(it)))
                }
                exclusionModes = TagExclusionMode.entries.map {
                    LabeledEntry(it, getString(AppStrings.forExclusionMode(it)))
                }
            }

            DropdownChoiceMenu(
                selectedOption = remember(inclusionMode) {
                    LabeledEntry(
                        inclusionMode,
                        inclusionModeString
                    )
                },
                options = inclusionModes,
                onOptionChange = { onInclusionModeChange(it.value) },
                label = { Text(stringResource(Res.string.filter_inclusion_mode)) }
            )

            DropdownChoiceMenu(
                selectedOption = remember(exclusionMode) {
                    LabeledEntry(exclusionMode, exclusionModeString)
                },
                options = exclusionModes,
                onOptionChange = { onExclusionModeChange(it.value) },
                label = { Text(stringResource(Res.string.filter_exclusion_mode)) }
            )
        }
    }
}

@Composable
internal fun TagsRow(
    tags: List<String>,
    includeTags: List<String>,
    excludeTags: List<String>,
    onTagSelect: (String) -> Unit
) {
    val maxTagNum = 30
    var isExpanded by remember { mutableStateOf(false) }
    val tagsToTake = if (isExpanded) tags.take(500) else tags.take(maxTagNum)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        // fork (upstream #137): a menu measures this at its natural width, all the chips side by side, which with a
        // few hundred tags is too wide for Compose to represent ("Can't represent a width"): a crash on "Show more".
        // A width limit (the menu's own) caps that natural width too
        modifier = Modifier.widthIn(max = 800.dp).animateContentSize()
    ) {
        tagsToTake.forEach { tag ->
            val includeType = when {
                includeTags.contains(tag) -> IncludeType.INCLUDE
                excludeTags.contains(tag) -> IncludeType.EXCLUDE
                else -> IncludeType.NONE
            }
            TagFilterChip(
                tag = tag,
                includeType = includeType,
                onSelect = onTagSelect
            )
        }

        if (tags.size > maxTagNum) {
            TextButton(
                onClick = { isExpanded = !isExpanded },
                shape = cornerShape(5.dp),
                modifier = Modifier.cursorForHand()
            ) {
                Text(
                    if (isExpanded) stringResource(Res.string.filter_tags_show_less)
                    else stringResource(Res.string.filter_tags_show_more),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private enum class IncludeType {
    INCLUDE, EXCLUDE, NONE
}

@Composable
private fun TagFilterChip(
    tag: String,
    includeType: IncludeType,
    onSelect: (String) -> Unit,
) {

    val (borderColor, textColor) = when (includeType) {
        IncludeType.INCLUDE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
        IncludeType.EXCLUDE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        IncludeType.NONE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.primary
    }

    NoPaddingChip(
        onClick = { onSelect(tag) },
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = borderColor
    ) {
        Text(
            tag.take(300),
            style = MaterialTheme.typography.labelLarge.copy(color = textColor),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun <T> DropdownMultiChoiceItem(
    option: LabeledEntry<T>,
    onOptionSelect: (LabeledEntry<T>) -> Unit,
    selected: Boolean,
) {
    DropdownMenuItem(
        text = { Text(text = option.label, fontWeight = if (selected) FontWeight.Medium else null) },
        onClick = { onOptionSelect(option) },
        modifier = Modifier.choiceRow(selected),
        leadingIcon = {
            if (selected) Icon(Icons.Default.CheckBox, null, tint = MaterialTheme.colorScheme.primary)
            else Icon(Icons.Default.CheckBoxOutlineBlank, null)
        }
    )
}

@Composable
private fun FilterLabelAndCount(label: String, includeCount: Int, excludeCount: Int = 0) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        if (includeCount > 0) {
            Text(
                " + $includeCount",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.secondary
                ),
            )
        }

        if (excludeCount > 0) {
            Text(
                " - $excludeCount",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.error
                ),
            )
        }
    }
}

data class LabeledEntry<T>(
    val value: T,
    val label: String
) {

    companion object {
        fun intEntry(value: Int) = LabeledEntry(value, value.toString())
        fun stringEntry(value: String): LabeledEntry<String> = LabeledEntry(value, value)

    }
}

