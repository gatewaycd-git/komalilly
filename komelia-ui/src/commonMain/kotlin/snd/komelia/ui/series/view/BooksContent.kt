// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import androidx.compose.ui.graphics.Color
import snd.komelia.ui.common.components.filterFieldPadding
import androidx.compose.foundation.layout.size
import snd.komelia.ui.series.SeriesFilterState
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_filter_oneshot
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_filter_release_date
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material3.TriStateCheckbox
import snd.komelia.ui.common.cards.CoverShape
import snd.komelia.ui.theme.cornerShape
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_reading_now
import snd.komelia.ui.heartbeat.LocalServerAvailability
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.components.SortFilterButton
import snd.komelia.ui.common.itemlist.LetterHeading
import snd.komelia.ui.library.BrowseFiltersSheet
import snd.komelia.ui.library.booksAppliedFilters
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_show_books
import androidx.compose.material3.FilterChip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_filter_per_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_filter_grid
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_filter_list
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_up_next
import snd.komga.client.book.KomgaBookId
import snd.komelia.ui.common.cards.cardAccent
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.animation.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_hide_filters
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_show_filters
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_book_filter_authors
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_book_filter_read_status
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_book_filter_sort
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_book_filter_tags
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_book_selection_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_books_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_no_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_no_books_on_device
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.model.BooksLayout
import snd.komelia.settings.model.BooksLayout.GRID
import snd.komelia.settings.model.BooksLayout.LIST
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.book.BooksFilterState
import snd.komelia.ui.book.BooksFilterState.BooksSort
import snd.komelia.ui.common.cards.BookDetailedListCard
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.components.FilterDropdownChoice
import snd.komelia.ui.common.components.FilterDropdownMultiChoice
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.common.components.PageSizeSelectionDropdown
import snd.komelia.ui.common.components.Pagination
import snd.komelia.ui.common.components.TagFiltersDropdownMenu
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.bulk.BookBulkActions
import snd.komelia.ui.common.menus.bulk.BooksBulkActionsContent
import snd.komelia.ui.common.menus.bulk.BulkActionsContainer
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.series.SeriesBooksState.BooksData
import snd.komelia.ui.series.SeriesFilterState.TagExclusionMode
import snd.komelia.ui.series.SeriesFilterState.TagInclusionMode
import snd.komelia.ui.strings.AppStrings
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.common.KomgaAuthor

fun LazyGridScope.seriesBooksContent(
    series: KomeliaSeries?,
    booksLoadState: LoadState<BooksData>,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
    onBooksLayoutChange: (BooksLayout) -> Unit,
    onBooksPageSizeChange: (Int) -> Unit,
    onPageChange: (Int) -> Unit,
    onBookSelect: (KomeliaBook) -> Unit,
    booksFilterState: BooksFilterState,
    bookContextMenuActions: BookMenuActions,
    scrollState: LazyGridState,
    /** Extra toolbar buttons after the page size selector, e.g. the library's actions menu. */
    toolbarActions: (@Composable () -> Unit)? = null,
    /** Series page: the book to read next gets an "Up next" highlight and finished books are dimmed. */
    upNextBookId: KomgaBookId? = null,
    /** The highlighted book is in progress ("Reading") rather than the next unread one ("Up next"). */
    upNextReading: Boolean = false,
    /** Browse > Books: no page numbers or page size; the screen loads more while scrolling. */
    endlessScroll: Boolean = false,
    /** Browse > Books: the count / Sort / applied-filter chips replace the toolbar's own count and button. */
    browseChips: (@Composable (totalBooks: Int) -> Unit)? = null,
    /** Browse > Books' "Split by letter": each book's letter; a pinned heading starts each letter. */
    letterOf: ((KomeliaBook) -> Char)? = null,
) {
    if (booksLoadState is LoadState.Success<BooksData>) {
        val booksState = booksLoadState.value
        item(span = { GridItemSpan(maxLineSpan) }) {
            BooksToolBar(
                series = series,
                booksLayout = booksState.layout,
                onBooksLayoutChange = onBooksLayoutChange,
                booksPageSize = booksState.pageSize,
                onBooksPageSizeChange = onBooksPageSizeChange,
                selectionMode = booksState.selectionMode,
                booksFilterState = booksFilterState,
                totalBookPages = booksState.totalPages,
                totalBooks = booksState.totalBooks,
                currentBookPage = booksState.currentPage,
                onPageChange = onPageChange,
                toolbarActions = toolbarActions,
                endlessScroll = endlessScroll,
                browseChips = browseChips,
            )
        }
        booksContent(
            books = booksState.books,
            onBookClick = onBookClick,
            onBookReadClick = onBookReadClick,
            bookMenuActions = bookContextMenuActions,
            selectionMode = booksState.selectionMode,
            selectedBooks = booksState.selectedBooks,
            onBookSelect = onBookSelect,
            layout = booksState.layout,
            upNextBookId = upNextBookId,
            upNextReading = upNextReading,
            // Browse says "nothing matches" under its chips instead
            showEmptyText = browseChips == null,
            letterOf = if (booksState.selectionMode) null else letterOf,
        )

        if (!booksState.selectionMode && !endlessScroll) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                val coroutineScope = rememberCoroutineScope()
                Pagination(
                    totalPages = booksState.totalPages,
                    currentPage = booksState.currentPage,
                    onPageChange = {
                        coroutineScope.launch {
                            scrollState.scrollToItem(
                                scrollState.layoutInfo.totalItemsCount - (booksState.books.size + 2)
                            )
                            onPageChange(it)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

    } else {
        item(span = { GridItemSpan(maxLineSpan) }) { LoadIndicator() }
    }
}

@Composable
private fun LoadIndicator() {
    val background = MaterialTheme.colorScheme.surfaceVariant
    val animatedColor = remember { Animatable(background.copy(alpha = .0f)) }
    LaunchedEffect(Unit) {
        while (true) {
            animatedColor.animateTo(background, tween(1000, 200))
            delay(1000)
            animatedColor.animateTo(background.copy(alpha = .1f), tween(1500))
        }
    }
    Box(
        modifier = Modifier
            .padding(vertical = 30.dp)
            .height(500.dp)
            .fillMaxWidth()
            .background(animatedColor.value)
            .clip(cornerShape(10.dp))
    )

}

private fun LazyGridScope.booksContent(
    books: List<KomeliaBook>,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
    bookMenuActions: BookMenuActions,

    selectionMode: Boolean,
    selectedBooks: List<KomeliaBook>,
    onBookSelect: (KomeliaBook) -> Unit,
    layout: BooksLayout,
    upNextBookId: KomgaBookId?,
    upNextReading: Boolean,
    showEmptyText: Boolean = true,
    letterOf: ((KomeliaBook) -> Char)? = null,
) {
    if (books.isEmpty()) {
        if (showEmptyText) item(span = { GridItemSpan(maxLineSpan) }) {
            // fork: offline or with the server down, only downloaded books are listed: a series with none of them
            // isn't empty, it's just not on this device
            val offlineData = LocalOfflineMode.current.collectAsState().value ||
                    (LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false)
            val text = if (offlineData) Res.string.series_no_books_on_device else Res.string.series_no_books
            Text(stringResource(text), modifier = Modifier.fillMaxWidth())
        }
    } else
        when (layout) {
            GRID -> {
                booksGrid(
                    books = books,
                    onBookClick = if (selectionMode) onBookSelect else onBookClick,
                    onBookReadClick = if (selectionMode) null else onBookReadClick,
                    bookMenuActions = if (selectionMode) null else bookMenuActions,

                    selectedBooks = selectedBooks,
                    onBookSelect = onBookSelect,
                    upNextBookId = if (selectionMode) null else upNextBookId,
                    upNextReading = upNextReading,
                    letterOf = letterOf,
                )
            }

            LIST -> booksList(
                books = books,
                onBookClick = if (selectionMode) onBookSelect else onBookClick,
                onBookReadClick = if (selectionMode) null else onBookReadClick,
                bookMenuActions = if (selectionMode) null else bookMenuActions,
                selectedBooks = selectedBooks,
                onBookSelect = onBookSelect,
                letterOf = letterOf,
            )
        }

}

@Composable
private fun BooksToolBar(
    series: KomeliaSeries?,
    booksLayout: BooksLayout,
    onBooksLayoutChange: (BooksLayout) -> Unit,
    booksPageSize: Int,
    onBooksPageSizeChange: (Int) -> Unit,
    selectionMode: Boolean,
    booksFilterState: BooksFilterState,

    totalBookPages: Int,
    totalBooks: Int,
    currentBookPage: Int,
    onPageChange: (Int) -> Unit,
    toolbarActions: (@Composable () -> Unit)?,
    endlessScroll: Boolean = false,
    browseChips: (@Composable (totalBooks: Int) -> Unit)? = null,
) {
    val width = LocalWindowWidth.current
    var showFilters by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (browseChips != null && !selectionMode) browseChips(totalBooks)
        else Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 5.dp)
        ) {

            series?.let {
                // offline (or showing downloads) only downloaded books are listed: count those, not the server's total
                val offlineData = LocalOfflineMode.current.collectAsState().value ||
                        (LocalServerAvailability.current?.unreachable?.collectAsState()?.value ?: false)
                val label = remember(series, offlineData, totalBooks) {
                    buildString {
                        if (offlineData) append(totalBooks)
                        else {
                            append(series.booksCount)
                            if (series.metadata.totalBookCount != null) append(" / ${series.metadata.totalBookCount}")
                        }
                    }
                }
                SuggestionChip(
                    onClick = {},
                    label = {
                        Text(
                            // fork: "1 / 3 books": with a total shown the word goes by the total
                            text = pluralStringResource(
                                Res.plurals.series_books_count,
                                if (offlineData) totalBooks else series.metadata.totalBookCount ?: series.booksCount,
                                label,
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    modifier = Modifier.padding(10.dp, 0.dp)
                )
            }
            // Browse > Books (no series): count every matching book, like the Series tab's counter
            if (series == null && totalBooks != 0) {
                SuggestionChip(
                    onClick = {},
                    label = {
                        Text(
                            text = pluralStringResource(Res.plurals.series_books_count, totalBooks, totalBooks),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    modifier = Modifier.padding(10.dp, 0.dp)
                )
            }

            if (selectionMode) {
                Spacer(Modifier.weight(1f))
            } else {

                // fork: sort and filters live in the one Sort & filter button (no duplicate dropdowns on wide screens)
                Spacer(Modifier.weight(1f))

            }

            // one "Sort & filter" button instead of filter icon + page size + two layout toggles
            if (!selectionMode) {
                SortFilterButton(
                    changed = booksFilterState.isChanged,
                    onClick = { showFilters = !showFilters },
                    modifier = Modifier.padding(end = 10.dp),
                )
                toolbarActions?.invoke()
            }
        }
        if (showFilters) {
            // a sheet from the bottom, the same as Browse's Filters (was a centred dialog)
            BrowseFiltersSheet(
                resultLabel = pluralStringResource(Res.plurals.browse_show_books, totalBooks, totalBooks),
                appliedCount = booksAppliedFilters(booksFilterState).size,
                onReset = booksFilterState::clearFilters,
                onDismiss = { showFilters = false },
            ) { _ ->
                BookFilterFields(
                    filterState = booksFilterState,
                    pageSize = if (endlessScroll) null else booksPageSize,
                    onPageSizeChange = onBooksPageSizeChange,
                    layout = booksLayout,
                    onLayoutChange = onBooksLayoutChange,
                )
            }
        }

        AnimatedVisibility(!selectionMode && !endlessScroll) {
            Pagination(
                totalPages = totalBookPages,
                currentPage = currentBookPage,
                onPageChange = onPageChange,
            )
        }
    }
}


@Composable
fun BooksBulkActionsToolbar(
    onCancel: () -> Unit,
    books: List<KomeliaBook>,
    actions: BookBulkActions,
    selectedBooks: List<KomeliaBook>,
    onBookSelect: (KomeliaBook) -> Unit,
) {
    BulkActionsContainer(
        onCancel = onCancel,
        selectedCount = selectedBooks.size,
        allSelected = books.size == selectedBooks.size,
        onSelectAll = {
            if (books.size == selectedBooks.size) books.forEach { onBookSelect(it) }
            else books.filter { it !in selectedBooks }.forEach { onBookSelect(it) }
        }
    ) {
        when (LocalWindowWidth.current) {
            FULL, EXPANDED -> {
                if (selectedBooks.isEmpty()) {
                    Text(stringResource(Res.string.series_book_selection_mode))
                } else {
                    Spacer(Modifier.weight(1f))
                    BooksBulkActionsContent(
                        books = selectedBooks,
                        actions = actions,
                        compact = false
                    )
                }
            }

            COMPACT, MEDIUM -> {}
        }
    }
}

@Composable
fun ExpandableBookFiltersRow(filterState: BooksFilterState) {
    var showFilters by remember { mutableStateOf(false) }
    val currentFilter = filterState.state.collectAsState().value
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            val widthModifier = Modifier.width(200.dp)

            SortOrder(
                sortOrder = currentFilter.sortOrder,
                filterState = filterState,
                modifier = widthModifier,
                withLabel = false
            )
            ReadStatusFilter(
                readStatus = currentFilter.readStatus,
                filterState = filterState,
                modifier = widthModifier,
                withLabel = false
            )

            AnimatedVisibility(showFilters && filterState.authorsOptions.isNotEmpty()) {
                AuthorsFilter(
                    authors = currentFilter.authors,
                    filterState = filterState,
                    modifier = widthModifier,
                    withLabel = false
                )
            }

            AnimatedVisibility(showFilters && filterState.tagOptions.isNotEmpty()) {
                TagsFilter(
                    includeTags = currentFilter.includeTags,
                    excludeTags = currentFilter.excludeTags,
                    inclusionMode = currentFilter.inclusionMode,
                    exclusionMode = currentFilter.exclusionMode,
                    filterState = filterState,
                    modifier = widthModifier,
                    withLabel = false
                )
            }
        }

        if (filterState.authorsOptions.isNotEmpty() || filterState.tagOptions.isNotEmpty()) {
            IconButton(onClick = { showFilters = !showFilters }, modifier = Modifier.cursorForHand()) {
                Icon(
                    imageVector = if (showFilters) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                    contentDescription = stringResource(
                        if (showFilters) Res.string.button_hide_filters else Res.string.button_show_filters
                    ),
                )
            }
        }
    }
}

/** The book filters (sort, read status, authors, tags) and view options, in the Filters sheet. */
@Composable
fun BookFilterFields(
    filterState: BooksFilterState,
    pageSize: Int? = null,
    onPageSizeChange: (Int) -> Unit = {},
    layout: BooksLayout? = null,
    onLayoutChange: (BooksLayout) -> Unit = {},
    /** The orders offered (Browse limits them while the A-Z strip is on; series pages keep all). */
    sortOptions: List<BooksSort> = BooksSort.entries,
) {
    val currentFilter = filterState.state.collectAsState().value
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SortOrder(
            sortOrder = currentFilter.sortOrder,
            options = sortOptions,
            filterState = filterState,
            modifier = Modifier.fillMaxWidth(),
            withLabel = true
        )
        ReadStatusFilter(
            readStatus = currentFilter.readStatus,
            filterState = filterState,
            modifier = Modifier.fillMaxWidth(),
            withLabel = true
        )

        if (filterState.authorsOptions.isNotEmpty())
            AuthorsFilter(
                authors = currentFilter.authors,
                filterState = filterState,
                modifier = Modifier.fillMaxWidth(),
                withLabel = true
            )

        if (filterState.tagOptions.isNotEmpty())
            TagsFilter(
                includeTags = currentFilter.includeTags,
                excludeTags = currentFilter.excludeTags,
                inclusionMode = currentFilter.inclusionMode,
                exclusionMode = currentFilter.exclusionMode,
                filterState = filterState,
                modifier = Modifier.fillMaxWidth(),
                withLabel = true
            )

        // Browse > Books: the release years and one-shots, as Series has them
        if (filterState.isBrowse) {
            if (filterState.releaseDateOptions.isNotEmpty()) FilterDropdownMultiChoice(
                selectedOptions = currentFilter.releaseDates.map { LabeledEntry.stringEntry(it) },
                options = filterState.releaseDateOptions.map { LabeledEntry.stringEntry(it) },
                onOptionSelect = { filterState.onReleaseDateSelect(it.value) },
                label = stringResource(Res.string.series_filter_release_date),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(40.dp).clip(cornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { filterState.onFormatToggle() }.cursorForHand(),
            ) {
                TriStateCheckbox(
                    state = when (currentFilter.oneshot) {
                        SeriesFilterState.Format.ANY -> ToggleableState.Off
                        SeriesFilterState.Format.ONESHOT -> ToggleableState.On
                        SeriesFilterState.Format.NOT_ONESHOT -> ToggleableState.Indeterminate
                    },
                    onClick = filterState::onFormatToggle,
                    modifier = Modifier.size(30.dp),
                )
                Text(stringResource(Res.string.series_filter_oneshot), style = MaterialTheme.typography.labelLarge)
            }
        }

        // view options live here too, so the toolbar needs only one button
        if (pageSize != null || layout != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pageSize != null) {
                    Text(stringResource(Res.string.sort_filter_per_page))
                    PageSizeSelectionDropdown(pageSize, onPageSizeChange)
                }
                if (layout != null) {
                    FilterChip(
                        selected = layout == GRID,
                        onClick = { onLayoutChange(GRID) },
                        label = { Text(stringResource(Res.string.sort_filter_grid)) },
                        leadingIcon = { Icon(Icons.Default.GridView, null) },
                    )
                    FilterChip(
                        selected = layout == LIST,
                        onClick = { onLayoutChange(LIST) },
                        label = { Text(stringResource(Res.string.sort_filter_list)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ViewList, null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SortOrder(
    sortOrder: BooksSort,
    filterState: BooksFilterState,
    modifier: Modifier,
    withLabel: Boolean,
    options: List<BooksSort> = BooksSort.entries,
) {
    FilterDropdownChoice(
        selectedOption = LabeledEntry(sortOrder, stringResource(AppStrings.forBookSort(sortOrder))),
        options = options.map { LabeledEntry(it, stringResource(AppStrings.forBookSort(it))) },
        onOptionChange = { filterState.onSortOrderChange(it.value) },
        label = if (withLabel) stringResource(Res.string.series_book_filter_sort) else null,
        modifier = modifier
    )
}

@Composable
private fun ReadStatusFilter(
    readStatus: List<KomgaReadStatus>,
    filterState: BooksFilterState,
    modifier: Modifier,
    withLabel: Boolean,
) {
    FilterDropdownMultiChoice(
        selectedOptions = readStatus.map { LabeledEntry(it, stringResource(AppStrings.forReadStatus(it))) },
        options = KomgaReadStatus.entries.map { LabeledEntry(it, stringResource(AppStrings.forReadStatus(it))) },
        onOptionSelect = { changed -> filterState.onReadStatusSelect(changed.value) },
        label = if (withLabel) stringResource(Res.string.series_book_filter_read_status) else null,
        placeholder = if (withLabel) null else stringResource(Res.string.series_book_filter_read_status),
        modifier = modifier
    )
}

@Composable
private fun AuthorsFilter(
    authors: List<KomgaAuthor>,
    filterState: BooksFilterState,
    modifier: Modifier,
    withLabel: Boolean,
) {
    FilterDropdownMultiChoice(
        selectedOptions = authors.map { LabeledEntry(it, it.name) },
        options = filterState.authorsOptions.map { LabeledEntry(it, it.name) },
        onOptionSelect = { changed -> filterState.onAuthorSelect(changed.value) },
        label = if (withLabel) stringResource(Res.string.series_book_filter_authors) else null,
        placeholder = if (withLabel) null else stringResource(Res.string.series_book_filter_authors),
        modifier = modifier
    )
}

@Composable
private fun TagsFilter(
    includeTags: List<String>,
    excludeTags: List<String>,
    inclusionMode: TagInclusionMode,
    exclusionMode: TagExclusionMode,
    filterState: BooksFilterState,
    modifier: Modifier,
    withLabel: Boolean,
) {
    TagFiltersDropdownMenu(
        allTags = filterState.tagOptions,
        includeTags = includeTags,
        excludeTags = excludeTags,
        onTagSelect = filterState::onTagSelect,
        onReset = filterState::resetTagFilters,

        inclusionMode = inclusionMode,
        onInclusionModeChange = filterState::onInclusionModeChange,
        exclusionMode = exclusionMode,
        onExclusionModeChange = filterState::onExclusionModeChange,

        label = if (withLabel) stringResource(Res.string.series_book_filter_tags) else null,
        placeholder = if (withLabel) null else stringResource(Res.string.series_book_filter_tags),
        contentPadding = filterFieldPadding,
        modifier = modifier.clip(cornerShape(5.dp)),
        inputFieldColor = MaterialTheme.colorScheme.surfaceVariant,
        inputFieldModifier = Modifier.fillMaxWidth()
    )
}

private fun LazyGridScope.booksGrid(
    books: List<KomeliaBook>,
    onBookClick: ((KomeliaBook) -> Unit)? = null,
    onBookReadClick: ((KomeliaBook, Boolean) -> Unit)? = null,
    bookMenuActions: BookMenuActions? = null,

    selectedBooks: List<KomeliaBook> = emptyList(),
    onBookSelect: ((KomeliaBook) -> Unit)? = null,
    upNextBookId: KomgaBookId? = null,
    upNextReading: Boolean = false,
    letterOf: ((KomeliaBook) -> Char)? = null,
) {
    books.forEachIndexed { i, book ->
        if (letterOf != null && (i == 0 || letterOf(book) != letterOf(books[i - 1]))) {
            val letter = letterOf(book)
            stickyHeader(key = "letter-$i-$letter") { LetterHeading(letter) }
        }
        // keyed by book, so a changed list (a page loaded, a book removed) only redraws what changed
        item(key = book.id.value) {
        Column {
            val upNext = book.id == upNextBookId
            BookImageCard(
                book = book,
                onBookClick = onBookClick?.let { { onBookClick(book) } },
                onBookReadClick = onBookReadClick?.let { { onBookReadClick(book, it) } },
                bookMenuActions = bookMenuActions,
                isSelected = selectedBooks.any { it.id == book.id },
                onSelect = onBookSelect?.let { { onBookSelect(book) } },
                // the book the Continue button opens: an accent outline and label. Read books are not faded:
                // grey/faded covers only mean "not available right now" (user, 2026-11-10); they keep their ✓ badge.
                // the outline hugs the cover, so it follows Cover corners (not Interface corners)
                modifier = if (upNext) Modifier.border(3.dp, cardAccent(), CoverShape) else Modifier,
            )
            // every card keeps the label's line while one book has it, so all rows stay evenly spaced
            if (upNextBookId != null) {
                Text(
                    stringResource(if (upNextReading) Res.string.series_reading_now else Res.string.series_up_next),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (upNext) cardAccent() else Color.Transparent,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(15.dp))
        }
        }

    }
}

fun LazyGridScope.booksList(
    books: List<KomeliaBook>,
    bookMenuActions: BookMenuActions? = null,
    onBookClick: ((KomeliaBook) -> Unit)? = null,
    onBookReadClick: ((KomeliaBook, Boolean) -> Unit)? = null,

    selectedBooks: List<KomeliaBook> = emptyList(),
    onBookSelect: ((KomeliaBook) -> Unit)? = null,
    letterOf: ((KomeliaBook) -> Char)? = null,
) {
    books.forEachIndexed { i, book ->
        if (letterOf != null && (i == 0 || letterOf(book) != letterOf(books[i - 1]))) {
            val letter = letterOf(book)
            stickyHeader(key = "letter-$i-$letter") { LetterHeading(letter) }
        }
        item(key = book.id.value, span = { GridItemSpan(maxLineSpan) }) {
            Column {
                BookDetailedListCard(
                    book = book,
                    onClick = onBookClick?.let { { onBookClick(book) } },
                    onBookReadClick = onBookReadClick?.let { { onBookReadClick(book, it) } },
                    bookMenuActions = bookMenuActions,
                    isSelected = selectedBooks.any { it.id == book.id },
                    onSelect = onBookSelect?.let { { onBookSelect(book) } },
                )
                Spacer(Modifier.height(15.dp))
            }
        }
    }
}
