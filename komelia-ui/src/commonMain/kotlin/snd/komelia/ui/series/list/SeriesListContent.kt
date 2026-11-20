// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.list

import snd.komelia.ui.common.itemlist.AlphabetJump
import snd.komelia.ui.common.components.SortFilterButton
import androidx.compose.foundation.layout.width
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_filter_per_page
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_bulk_select_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_list_series_count
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.common.components.PageSizeSelectionDropdown
import snd.komelia.ui.common.itemlist.SeriesLazyCardGrid
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.common.menus.bulk.BottomPopupBulkActionsPanel
import snd.komelia.ui.common.menus.bulk.BulkActionsContainer
import snd.komelia.ui.common.menus.bulk.SeriesBulkActionsContent
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.series.SeriesFilterState
import snd.komelia.ui.series.view.SeriesFilterContent

@Composable
fun SeriesListContent(
    series: List<KomeliaSeries>,
    seriesTotalCount: Int,
    seriesActions: SeriesMenuActions,
    onSeriesClick: (KomeliaSeries) -> Unit,

    editMode: Boolean,
    onEditModeChange: (Boolean) -> Unit,
    selectedSeries: List<KomeliaSeries>,
    onSeriesSelect: (KomeliaSeries) -> Unit,

    isLoading: Boolean,
    filterState: SeriesFilterState?,

    totalPages: Int,
    currentPage: Int,
    pageSize: Int,
    onPageChange: (Int) -> Unit,
    onPageSizeChange: (Int) -> Unit,

    minSize: Dp,
    /** Extra toolbar buttons after the page size selector, e.g. the library's actions menu. */
    toolbarActions: (@Composable () -> Unit)? = null,
    /** Browse: load more while scrolling instead of page numbers (and no page size choice). */
    onLoadMore: (() -> Unit)? = null,
    /** Browse: the count / Sort / applied-filter chips replace the toolbar (filters open from the header). */
    browseChips: (@Composable () -> Unit)? = null,
    /** fork: Browse's A-Z strip, when on and sorted by title. */
    alphabet: AlphabetJump? = null,
    /** fork: Browse's "Split by letter": each series' letter for the pinned headings. */
    letterOf: ((KomeliaSeries) -> Char)? = null,
) {
    Column {
        if (editMode) {
            BulkActionsToolbar(
                onCancel = { onEditModeChange(false) },
                series = series,
                selectedSeries = selectedSeries,
                onSeriesSelect = onSeriesSelect
            )
        }

        SeriesLazyCardGrid(
            series = series,
            onSeriesClick = if (editMode) onSeriesSelect else onSeriesClick,
            seriesMenuActions = if (editMode) null else seriesActions,

            selectedSeries = selectedSeries,
            onSeriesSelect = onSeriesSelect,

            totalPages = totalPages,
            currentPage = currentPage,
            onPageChange = onPageChange,

            beforeContent = {
                if (browseChips != null) AnimatedVisibility(!editMode) {
                    Box {
                        if (isLoading) {
                            LinearProgressIndicator(
                                color = MaterialTheme.colorScheme.tertiary,
                                trackColor = Color.Transparent,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        browseChips()
                    }
                } else AnimatedVisibility(!editMode) {
                    ToolBar(
                        seriesTotalCount = seriesTotalCount,
                        pageSize = pageSize,
                        onPageSizeChange = onPageSizeChange,
                        isLoading = isLoading,
                        filterState = filterState,
                        toolbarActions = toolbarActions,
                        showPageSize = onLoadMore == null,
                    )
                }

            },
            minSize = minSize,
            onLoadMore = onLoadMore,
            alphabet = if (editMode) null else alphabet,
            letterOf = letterOf,
        )
        val width = LocalWindowWidth.current
        if ((width == COMPACT || width == MEDIUM) && selectedSeries.isNotEmpty()) {
            BottomPopupBulkActionsPanel {
                SeriesBulkActionsContent(selectedSeries, true)
            }
        }
    }
}

@Composable
private fun BulkActionsToolbar(
    onCancel: () -> Unit,
    series: List<KomeliaSeries>,
    selectedSeries: List<KomeliaSeries>,
    onSeriesSelect: (KomeliaSeries) -> Unit,
) {
    BulkActionsContainer(
        onCancel = onCancel,
        selectedCount = selectedSeries.size,
        allSelected = series.size == selectedSeries.size,
        onSelectAll = {
            if (series.size == selectedSeries.size) series.forEach { onSeriesSelect(it) }
            else series.filter { it !in selectedSeries }.forEach { onSeriesSelect(it) }
        }
    ) {
        when (LocalWindowWidth.current) {
            FULL, EXPANDED -> {
                if (selectedSeries.isEmpty()) {
                    Text(stringResource(Res.string.series_bulk_select_desc))
                } else {
                    Spacer(Modifier.weight(1f))
                    SeriesBulkActionsContent(selectedSeries, false)
                }
            }

            COMPACT, MEDIUM -> {}
        }
    }
}

@Composable
private fun ToolBar(
    seriesTotalCount: Int,
    pageSize: Int,
    onPageSizeChange: (Int) -> Unit,
    isLoading: Boolean,
    filterState: SeriesFilterState?,
    toolbarActions: (@Composable () -> Unit)?,
    showPageSize: Boolean,
) {
    Box {
        if (isLoading) {
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.tertiary,
                trackColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth().animateContentSize(),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            var showFilters by remember { mutableStateOf(false) }

            if (filterState != null) {
                AnimatedVisibility(visible = showFilters) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        SeriesFilterContent(
                            filterState = filterState,
                            onDismiss = { showFilters = false }
                        )
                        // view option moved here from the toolbar (not needed while scrolling endlessly)
                        if (showPageSize) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(Res.string.sort_filter_per_page))
                            Spacer(Modifier.width(12.dp))
                            PageSizeSelectionDropdown(pageSize, onPageSizeChange)
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {

                if (seriesTotalCount != 0) {
                    SuggestionChip(
                        onClick = {},
                        label = {
                            Text(
                                pluralStringResource(
                                    Res.plurals.series_list_series_count,
                                    seriesTotalCount,
                                    seriesTotalCount
                                )
                            )
                        },
                    )

                    Spacer(Modifier.weight(1f))

                    // one "Sort & filter" button (the filter panel also holds the page size)
                    if (filterState != null) {
                        SortFilterButton(
                            changed = filterState.isChanged,
                            onClick = { showFilters = !showFilters },
                        )
                    } else PageSizeSelectionDropdown(pageSize, onPageSizeChange)
                } else if (toolbarActions != null) {
                    Spacer(Modifier.weight(1f))
                }
                toolbarActions?.invoke()
            }
        }
    }
}
