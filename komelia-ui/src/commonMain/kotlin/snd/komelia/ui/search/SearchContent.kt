// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.search

import snd.komelia.ui.common.cards.coverGridCells
import snd.komelia.ui.theme.LocalPageLayout
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.Dp
import snd.komelia.ui.common.cards.SeriesImageCard
import snd.komelia.ui.common.cards.BookImageCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.search_books_tab
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.search_no_results_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.search_no_results_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.search_series_tab
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.search.SearchViewModel.SearchResultsTab

@Composable
fun SearchContent(
    query: String,
    searchType: SearchResultsTab,
    onSearchTypeChange: (SearchResultsTab) -> Unit,

    bookResults: List<KomeliaBook>,
    bookCurrentPage: Int,
    bookTotalPages: Int,
    onBookPageChange: (Int) -> Unit,
    onBookClick: (KomeliaBook) -> Unit,

    seriesResults: List<KomeliaSeries>,
    seriesCurrentPage: Int,
    seriesTotalPages: Int,
    onSeriesPageChange: (Int) -> Unit,
    onSeriesClick: (KomeliaSeries) -> Unit,
    cardWidth: Dp,
) {
    if (query.isNotBlank() && bookResults.isEmpty() && seriesResults.isEmpty()) {
        EmptySearchResults()
        return
    }

    Box(
        contentAlignment = Alignment.TopCenter
    ) {
        val widthModifier = when (LocalWindowWidth.current) {
            WindowSizeClass.COMPACT, WindowSizeClass.MEDIUM -> Modifier.fillMaxWidth()
            WindowSizeClass.EXPANDED -> Modifier.fillMaxWidth(.8f)
            WindowSizeClass.FULL -> Modifier.width(1200.dp)
        }
        val scrollState = rememberLazyGridState()

        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SearchToolBar(
                searchType = searchType,
                onSearchTypeChange = onSearchTypeChange,
                hasSeries = seriesResults.isNotEmpty(),
                hasBooks = bookResults.isNotEmpty(),
                modifier = widthModifier
            )

            // the same cover grid as Browse (with badges), instead of tall rows that fit ~5 results per screen
            LazyVerticalGrid(
                state = scrollState,
                columns = coverGridCells(cardWidth),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
                // the page margin (16 / 24 / 32dp), as in Browse
                modifier = widthModifier.padding(horizontal = LocalPageLayout.current.margin),
            ) {
                when (searchType) {
                    SearchResultsTab.SERIES -> {
                        items(seriesResults, key = { "series-${it.id.value}" }) { series ->
                            SeriesImageCard(
                                series = series,
                                onSeriesClick = { onSeriesClick(series) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Pagination(
                                totalPages = seriesTotalPages,
                                currentPage = seriesCurrentPage,
                                onPageChange = onSeriesPageChange
                            )
                        }
                    }

                    SearchResultsTab.BOOKS -> {
                        items(bookResults, key = { "book-${it.id.value}" }) { book ->
                            BookImageCard(
                                book = book,
                                onBookClick = { onBookClick(book) },
                                showSeriesTitle = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Pagination(
                                totalPages = bookTotalPages,
                                currentPage = bookCurrentPage,
                                onPageChange = onBookPageChange
                            )
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun EmptySearchResults() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(100.dp))
        Text(
            stringResource(Res.string.search_no_results_title),
            style = MaterialTheme.typography.titleLarge
        )
        Text(stringResource(Res.string.search_no_results_body))
    }
}

@Composable
fun SearchToolBar(
    searchType: SearchResultsTab,
    onSearchTypeChange: (SearchResultsTab) -> Unit,
    hasSeries: Boolean,
    hasBooks: Boolean,
    modifier: Modifier
) {
    if (!hasSeries && !hasBooks) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        // fork: the chips start at the page margin, lined up with the results
        modifier = modifier.padding(horizontal = LocalPageLayout.current.margin)
    ) {


        val chipColors = FilterChipDefaults.filterChipColors(

            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )
        if (hasSeries) {
            FilterChip(
                onClick = { onSearchTypeChange(SearchResultsTab.SERIES) },
                selected = searchType == SearchResultsTab.SERIES,
                label = { Text(stringResource(Res.string.search_series_tab)) },
                colors = chipColors,
                border = null,
            )
        }
        if (hasBooks) {
            FilterChip(
                onClick = { onSearchTypeChange(SearchResultsTab.BOOKS) },
                selected = searchType == SearchResultsTab.BOOKS,
                label = { Text(stringResource(Res.string.search_books_tab)) },
                colors = chipColors,
                border = null,
            )
        }
    }
}

