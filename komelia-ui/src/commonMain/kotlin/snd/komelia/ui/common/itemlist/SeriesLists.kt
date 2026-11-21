// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.itemlist

import snd.komelia.ui.common.cards.coverGridCells
import snd.komelia.ui.theme.LocalPageLayout
import snd.komelia.ui.common.components.LoadMoreOnScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyGridState
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.common.cards.DraggableImageCard
import snd.komelia.ui.common.cards.SeriesImageCard
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.VerticalScrollbarWithFullSpans

@Composable
fun SeriesLazyCardGrid(
    series: List<KomeliaSeries>,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions?,

    selectedSeries: List<KomeliaSeries> = emptyList(),
    onSeriesSelect: ((KomeliaSeries) -> Unit)? = null,

    reorderable: Boolean = false,
    onReorder: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onReorderDragStateChange: (dragging: Boolean) -> Unit = {},

    totalPages: Int,
    currentPage: Int,
    onPageChange: (Int) -> Unit,
    minSize: Dp = 200.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    /** When set, the grid loads more as it's scrolled instead of showing page numbers. */
    onLoadMore: (() -> Unit)? = null,
    /** fork: the A-Z strip at the right edge (Browse, sorted by title). */
    alphabet: AlphabetJump? = null,
    /** fork: "Split by letter": each series' letter; a pinned heading starts each letter. */
    letterOf: ((KomeliaSeries) -> Char)? = null,

    modifier: Modifier = Modifier,

    beforeContent: @Composable () -> Unit = {},
) {
    val coroutineScope = rememberCoroutineScope()
    val reorderableLazyGridState = rememberReorderableLazyGridState(
        lazyGridState = gridState,
        onMove = { from, to -> onReorder(from.index - 1, to.index - 1) }
    )
    LaunchedEffect(reorderableLazyGridState.isAnyItemDragging) {
        onReorderDragStateChange(reorderableLazyGridState.isAnyItemDragging)
    }


    Box(modifier) {
        LazyVerticalGrid(
            state = gridState,
            columns = coverGridCells(minSize),
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
            contentPadding = PaddingValues(bottom = 50.dp),
            // fork: the screen's page margin (16 / 24 / 32dp)
            modifier = Modifier.padding(
                start = LocalPageLayout.current.margin,
                end = LocalPageLayout.current.margin + if (alphabet != null) AlphabetStripWidth / 2 else 0.dp,
            )
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                beforeContent()
            }

            val all = series
            all.forEachIndexed { i, series ->
                if (letterOf != null && (i == 0 || letterOf(series) != letterOf(all[i - 1]))) {
                    val letter = letterOf(series)
                    stickyHeader(key = "letter-$i-$letter") { LetterHeading(letter) }
                }
                item(key = series.id.value) {
                val isSelected = remember(selectedSeries) { selectedSeries.any { it.id == series.id } }
                DraggableImageCard(
                    key = series.id.value,
                    dragEnabled = reorderable,
                    reorderableState = reorderableLazyGridState
                ) {
                    SeriesImageCard(
                        series = series,
                        onSeriesClick = { onSeriesClick(series) },
                        seriesMenuActions = seriesMenuActions,
                        isSelected = isSelected,
                        onSeriesSelect = onSeriesSelect?.let { { onSeriesSelect(series) } },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                }
            }

            if (onLoadMore == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Pagination(
                    totalPages = totalPages,
                    currentPage = currentPage,
                    onPageChange = {
                        coroutineScope.launch {
                            onPageChange(it)
                            gridState.scrollToItem(0)
                        }
                    }
                )
            }
        }

        VerticalScrollbarWithFullSpans(gridState, Modifier.align(Alignment.TopEnd), 2)
        // the header row (beforeContent) comes before the first series
        if (alphabet != null && alphabet.letters.isNotEmpty()) {
            val headings = remember(series, letterOf) {
                letterOf?.let { f -> letterHeadings(series.size) { f(series[it]) } }.orEmpty()
            }
            AlphabetStrip(alphabet, gridState, itemsBefore = 1, headings = headings, loadedCount = series.size)
        }
    }
    if (onLoadMore != null) LoadMoreOnScroll(gridState, onLoadMore)
}

@Composable
private fun LazyGridItemScope.DraggableSeriesCard(
    series: KomeliaSeries,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions?,
    isSelected: Boolean = false,
    onSeriesSelect: ((KomeliaSeries) -> Unit)?,
    reorderableState: ReorderableLazyGridState
) {
    val platform = LocalPlatform.current
    ReorderableItem(reorderableState, key = series.id.value) {
        if (platform == PlatformType.MOBILE) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SeriesImageCard(
                    series = series,
                    onSeriesClick = { onSeriesClick(series) },
                    seriesMenuActions = seriesMenuActions,
                    isSelected = isSelected,
                    onSeriesSelect = onSeriesSelect?.let { { onSeriesSelect(series) } },
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .fillMaxWidth()
                        .draggableHandle()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.DragHandle, null) }
            }
        } else {
            SeriesImageCard(
                series = series,
                onSeriesClick = { onSeriesClick(series) },
                seriesMenuActions = seriesMenuActions,
                isSelected = isSelected,
                onSeriesSelect = onSeriesSelect?.let { { onSeriesSelect(series) } },
                modifier = Modifier.fillMaxSize().draggableHandle()
            )
        }
    }
}