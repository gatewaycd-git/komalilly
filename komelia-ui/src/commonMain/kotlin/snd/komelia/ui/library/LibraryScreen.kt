// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.lazy.rememberLazyListState
import snd.komelia.ui.common.components.draggedByMouse
import snd.komelia.ui.common.components.BudTitleRow
import androidx.compose.foundation.layout.RowScope
import snd.komelia.ui.common.cards.coverGridCells
import snd.komelia.ui.common.cards.screenCardWidth
import snd.komelia.ui.LocalAlphabetStrip
import snd.komelia.ui.common.itemlist.AlphabetJump
import snd.komelia.ui.common.itemlist.letterOf
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.common.itemlist.letterHeadings
import snd.komelia.ui.common.itemlist.AlphabetStrip
import snd.komelia.ui.common.itemlist.AlphabetStripWidth
import snd.komelia.ui.common.itemlist.uncountedLetters
import snd.komelia.ui.book.BooksFilterState
import snd.komelia.ui.LocalEndlessScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.saveable.rememberSaveable
import org.jetbrains.compose.resources.pluralStringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_search_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_search_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_show_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_show_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_list_series_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_books_count
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sort_filter_per_page
import snd.komelia.ui.common.components.PageSizeSelectionDropdown
import snd.komelia.ui.series.view.SeriesFilterContent
import snd.komelia.ui.series.view.BookFilterFields
import snd.komelia.ui.common.components.LoadMoreOnScroll
import snd.komelia.ui.series.view.BooksBulkActionsToolbar
import snd.komelia.ui.common.menus.bulk.BottomPopupBulkActionsPanel
import snd.komelia.ui.common.menus.bulk.BooksBulkActionsContent
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalDataSourceKey
import androidx.compose.foundation.layout.Arrangement
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.LocalWindowWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.theme.LocalPageLayout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_title
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_all_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_collections
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_readlists
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_tab_series
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalReloadEvents
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.collection.CollectionScreen
import snd.komelia.ui.common.components.AppFilterChipDefaults
import snd.komelia.ui.common.components.ScreenBackButton
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.library.LibraryTab.BOOKS
import snd.komelia.ui.library.LibraryTab.COLLECTIONS
import snd.komelia.ui.library.LibraryTab.READ_LISTS
import snd.komelia.ui.library.LibraryTab.SERIES
import snd.komelia.ui.library.view.LibraryCollectionsContent
import snd.komelia.ui.library.view.LibraryReadListsContent
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.ScreenPullToRefreshBox
import snd.komelia.ui.readlist.ReadListScreen
import snd.komelia.ui.series.list.SeriesListContent
import snd.komelia.ui.series.seriesScreen
import snd.komelia.ui.series.SeriesBooksState
import snd.komelia.ui.series.view.seriesBooksContent
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.reader.readerScreen
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import snd.komelia.ui.home.TWO_ROW_HEADER_BELOW
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.jvm.Transient

class LibraryScreen(
    val libraryId: KomgaLibraryId? = null,
    @Transient
    private val seriesFilter: SeriesScreenFilter? = null,
    /** fork: several libraries at once (with [libraryId] null) */
    val severalLibraries: List<KomgaLibraryId> = emptyList(),
) : ReloadableScreen {
    /** The libraries listed; none named: all of them. */
    val libraryIds: List<KomgaLibraryId> get() = libraryId?.let { listOf(it) } ?: severalLibraries


    override val key: ScreenKey = "${LibraryChoice.stored(libraryIds)}_${seriesFilter.hashCode()}"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel("${LibraryChoice.stored(libraryIds)}:${LocalDataSourceKey.current}") {
            viewModelFactory.getLibraryViewModel(libraryIds)
        }
        val reloadEvents = LocalReloadEvents.current

        val tabs = LocalBrowseTabs.current
        LaunchedEffect(vm) {
            vm.initialize(seriesFilter, tabs.asked)
            reloadEvents.collect { vm.reload() }
        }
        LaunchedEffect(vm, tabs.asked) {
            tabs.asked?.let(vm::openTab)
            tabs.asked = null
        }
        LaunchedEffect(vm.currentTab) { tabs.shown = vm.currentTab }
        DisposableEffect(vm) {
            vm.startKomgaEventHandler()
            onDispose { vm.stopKomgaEventHandler() }
        }

        // fork: one search for Series and Books (it follows to the other tab), filters in a sheet
        var searchTerm by rememberSaveable { mutableStateOf(vm.seriesTabState.filterState.state.value.searchTerm) }
        var showFilters by remember { mutableStateOf(false) }
        val focusManager = LocalFocusManager.current
        // vm too: switching between the server and the downloads makes a new one, which must get the search as well
        LaunchedEffect(vm, searchTerm, vm.currentTab) {
            when (vm.currentTab) {
                SERIES -> vm.seriesTabState.filterState.onSearchTermChange(searchTerm)
                BOOKS -> vm.booksTabState.filterState.onSearchTermChange(searchTerm)
                else -> {}
            }
        }
        val seriesFilters = seriesAppliedFilters(vm.seriesTabState.filterState, vm::clearLibraryGroup)
        val booksFilters = booksAppliedFilters(vm.booksTabState.filterState, vm::clearLibraryGroup)
        val headerSearch = when (vm.currentTab) {
            SERIES, BOOKS -> BrowseHeaderSearch(
                term = searchTerm,
                onTermChange = { searchTerm = it },
                placeholder = stringResource(
                    if (vm.currentTab == SERIES) Res.string.browse_search_series else Res.string.browse_search_books
                ),
                filterCount = if (vm.currentTab == SERIES) seriesFilters.size else booksFilters.size,
                onFiltersClick = {
                    // otherwise the search box takes focus back (and the keyboard opens) when the sheet closes
                    focusManager.clearFocus()
                    showFilters = true
                },
            )

            else -> null
        }
        if (showFilters) {
            when (vm.currentTab) {
                SERIES -> SeriesFiltersSheet(vm.seriesTabState, seriesFilters.size, vm::clearSeriesFilters) {
                    showFilters = false
                }
                BOOKS -> BooksFiltersSheet(vm.booksTabState, booksFilters.size, vm::clearBooksFilters) {
                    showFilters = false
                }
                else -> showFilters = false
            }
        }

        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::pullToRefresh) {
            // fork: with no library there is nothing to load: that it can't be is no error
            val noLibraries = noLibraries()
            val state = vm.state.collectAsState().value
            when {
                state is Error && noLibraries == null ->
                    ErrorContent(exception = state.exception, onReload = vm::reload)

                else -> {
                    Column {
                        if (vm.showToolbar.collectAsState().value) {
                            LibraryToolBar(
                                search = headerSearch.takeIf { noLibraries == null },
                                libraryIds = vm.libraries.collectAsState().value,
                                currentTab = vm.currentTab,
                                collectionsCount = vm.collectionsCount,
                                readListsCount = vm.readListsCount,
                                onBrowseClick = vm::toBrowseTab,
                                onBooksClick = vm::toBooksTab,
                                onCollectionsClick = vm::toCollectionsTab,
                                onReadListsClick = vm::toReadListsTab,
                                libraryActions = vm.libraryActions(),
                            )
                        }

                        if (noLibraries != null) NoLibrariesContent(noLibraries)
                        else when (vm.currentTab) {
                            // the library's actions (scan, refresh metadata, ...) live only in the libraries drawer
                            SERIES -> BrowseTab(
                                seriesTabState = vm.seriesTabState,
                                applied = seriesFilters,
                                onClearAll = vm::clearSeriesFilters,
                                split = vm.splitSeries.collectAsState().value,
                                onSplitChange = { vm.setSplitSeries(it) },
                            )
                            BOOKS -> BooksTab(
                                booksState = vm.booksTabState,
                                cardWidth = screenCardWidth(vm.cardWidth.collectAsState().value),
                                applied = booksFilters,
                                onClearAll = vm::clearBooksFilters,
                                split = vm.splitBooks.collectAsState().value,
                                onSplitChange = { vm.setSplitBooks(it) },
                            )

                            COLLECTIONS -> CollectionsTab(vm.collectionsTabState, groupChip(vm))
                            READ_LISTS -> ReadListsTab(vm.readListsTabState, groupChip(vm))
                        }
                    }
                }
            }
            BackPressHandler { navigator.pop() }
        }
    }

    @Composable
    private fun BrowseTab(
        seriesTabState: LibrarySeriesTabState,
        applied: List<AppliedFilter>,
        onClearAll: () -> Unit,
        split: Boolean,
        onSplitChange: (Boolean) -> Unit,
    ) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(seriesTabState) { seriesTabState.initialize(seriesFilter) }
        DisposableEffect(seriesTabState) {
            seriesTabState.startKomgaEventHandler()
            onDispose { seriesTabState.stopKomgaEventHandler() }
        }

        when (val state = seriesTabState.state.collectAsState().value) {
            is Error -> ErrorContent(
                exception = state.exception,
                onReload = seriesTabState::reload
            )

            else -> {
                val loading = state is Loading || state is Uninitialized
                val endless = LocalEndlessScroll.current
                val sort = seriesTabState.filterState.state.collectAsState().value.sortOrder
                val letters = seriesTabState.letters.collectAsState().value
                    ?: uncountedLetters(descending = sort == LibrarySeriesTabState.SeriesSort.TITLE_DESC)
                val pageSize = seriesTabState.pageLoadSize.collectAsState().value
                // there with the covers, not once its letters are counted, which moved them; hidden when nothing
                // matches
                val hasStrip = LocalAlphabetStrip.current && seriesTabState.series.isNotEmpty() &&
                    sort in LibrarySeriesTabState.SeriesSort.STRIP
                val alphabet = if (!hasStrip) null else AlphabetJump(
                    letters,
                    seriesTabState::loadUpTo,
                    listOffset = if (endless) 0 else (seriesTabState.currentSeriesPage - 1) * pageSize,
                )
                SeriesListContent(
                    series = seriesTabState.series,
                    seriesActions = seriesTabState.seriesMenuActions(),
                    seriesTotalCount = seriesTabState.totalSeriesCount,
                    onSeriesClick = { navigator.push(seriesScreen(it)) },

                    editMode = seriesTabState.isInEditMode.collectAsState().value,
                    onEditModeChange = seriesTabState::onEditModeChange,
                    selectedSeries = seriesTabState.selectedSeries,
                    onSeriesSelect = seriesTabState::onSeriesSelect,

                    isLoading = loading,
                    filterState = seriesTabState.filterState,

                    currentPage = seriesTabState.currentSeriesPage,
                    totalPages = seriesTabState.totalSeriesPages,
                    pageSize = pageSize,
                    onPageSizeChange = seriesTabState::onPageSizeChange,
                    onPageChange = seriesTabState::onPageChange,

                    minSize = screenCardWidth(seriesTabState.cardWidth.collectAsState().value),
                    onLoadMore = if (LocalEndlessScroll.current) seriesTabState::loadMore else null,
                    alphabet = alphabet,
                    // "Split by letter": a pinned heading per letter of the sort title
                    letterOf = if (alphabet != null && split) { s -> letterOf(s.metadata.titleSort) } else null,
                    browseChips = {
                        val total = seriesTabState.totalSeriesCount
                        val searching = seriesTabState.filterState.state.collectAsState().value.searchTerm.isNotBlank()
                        BrowseFilterChipsRow(
                            countLabel = if (loading && total == 0) null
                            else pluralStringResource(Res.plurals.series_list_series_count, total, total),
                            sortChoices = seriesSortChoices(seriesTabState.filterState),
                            applied = applied,
                            onClearAll = onClearAll,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            noResults = !loading && total == 0 &&
                                (applied.isNotEmpty() || searching),
                            split = if (alphabet != null) split else null,
                            onSplitChange = onSplitChange,
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun BooksTab(
        booksState: SeriesBooksState,
        cardWidth: Dp,
        applied: List<AppliedFilter>,
        onClearAll: () -> Unit,
        split: Boolean,
        onSplitChange: (Boolean) -> Unit,
    ) {
        val navigator = LocalNavigator.currentOrThrow
        val coroutineScope = rememberCoroutineScope()
        LaunchedEffect(booksState) { booksState.initialize() }
        DisposableEffect(booksState) {
            booksState.startKomgaEventHandler()
            onDispose { booksState.stopKomgaEventHandler() }
        }
        val loadState = booksState.state.collectAsState().value
        if (loadState is Error) {
            ErrorContent(exception = loadState.exception, onReload = {
                coroutineScope.launch { booksState.reload() }
            })
            return
        }
        val scrollState = rememberLazyGridState()
        // long-press selection: the same select-all / bulk actions (download, mark read, ...) as a series page
        val booksData = (loadState as? LoadState.Success<SeriesBooksState.BooksData>)?.value
        if (booksData != null && booksData.selectionMode) {
            BooksBulkActionsToolbar(
                onCancel = { booksState.setSelectionMode(false) },
                books = booksData.books,
                actions = booksState.bookBulkMenuActions(),
                selectedBooks = booksData.selectedBooks,
                onBookSelect = booksState::onBookSelect,
            )
            BackPressHandler { booksState.setSelectionMode(false) }
        }
        val width = LocalWindowWidth.current
        val narrow = width == COMPACT || width == MEDIUM
        if (booksData != null && narrow && booksData.selectedBooks.isNotEmpty()) {
            BottomPopupBulkActionsPanel {
                BooksBulkActionsContent(
                    books = booksData.selectedBooks,
                    actions = booksState.bookBulkMenuActions(),
                    compact = true,
                )
            }
        }
        val endlessScroll = LocalEndlessScroll.current
        val sort = booksState.filterState.state.collectAsState().value.sortOrder
        // the A-Z strip, as on the Series tab: on, sorted by title or number, and not while selecting books. Its
        // room is there from the start and stays while selecting: the covers moved when it came and went
        val stripRoom = LocalAlphabetStrip.current && sort in BooksFilterState.BooksSort.STRIP
        val letters = booksState.letters.collectAsState().value ?: uncountedLetters(
            descending = sort == BooksFilterState.BooksSort.TITLE_DESC || sort == BooksFilterState.BooksSort.NUMBER_DESC
        )
        val alphabet = booksData?.takeIf { stripRoom && it.books.isNotEmpty() && !it.selectionMode }?.let {
            val offset = if (endlessScroll) 0 else (it.currentPage - 1) * it.pageSize
            AlphabetJump(letters, booksState::loadUpTo, listOffset = offset)
        }
        // "Split by letter": by title, or by series name in the number order
        val seriesLetters = booksState.seriesLetters.collectAsState().value
        val bookLetter: ((KomeliaBook) -> Char)? = when {
            alphabet == null || !split -> null
            sort.groupsBySeries -> { book -> seriesLetters[book.seriesId] ?: letterOf(book.seriesTitle) }
            else -> { book -> letterOf(book.metadata.title) }
        }
        val headings = remember(booksData?.books, bookLetter) {
            val books = booksData?.books.orEmpty()
            bookLetter?.let { f -> letterHeadings(books.size) { f(books[it]) } }.orEmpty()
        }
        Box {
        LazyVerticalGrid(
            state = scrollState,
            columns = coverGridCells(cardWidth),
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            contentPadding = PaddingValues(bottom = 50.dp),
            // the same page margin as the Series tab, so both tabs line up
            modifier = Modifier.padding(
                start = LocalPageLayout.current.margin,
                end = LocalPageLayout.current.margin + if (stripRoom) AlphabetStripWidth / 2 else 0.dp,
            ),
        ) {
            seriesBooksContent(
                series = null,
                booksLoadState = loadState,
                onBookClick = { navigator.push(bookScreen(it)) },
                onBookReadClick = { book, markProgress -> navigator.parent?.push(readerScreen(book, markProgress)) },
                onBooksLayoutChange = booksState::onBookLayoutChange,
                onBooksPageSizeChange = booksState::onBookPageSizeChange,
                onPageChange = booksState::onPageChange,
                onBookSelect = booksState::onBookSelect,
                booksFilterState = booksState.filterState,
                bookContextMenuActions = booksState.bookMenuActions(),
                scrollState = scrollState,
                endlessScroll = endlessScroll,
                browseChips = { total ->
                    BrowseFilterChipsRow(
                        countLabel = pluralStringResource(Res.plurals.series_books_count, total, total),
                        sortChoices = booksSortChoices(booksState.filterState),
                        applied = applied,
                        onClearAll = onClearAll,
                        // the Series grid puts its row spacing (15dp) under the chips; the books grid doesn't
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp + 15.dp),
                        noResults = total == 0,
                        split = if (stripRoom && total > 0) split else null,
                        onSplitChange = onSplitChange,
                    )
                },
                letterOf = bookLetter,
            )
        }
        // the chips row comes before the first book
        if (alphabet != null && letters.isNotEmpty()) AlphabetStrip(
            alphabet, scrollState, itemsBefore = 1, headings = headings,
            loadedCount = booksData?.books?.size ?: 0,
        )
        }
        if (endlessScroll) LoadMoreOnScroll(scrollState, booksState::loadMore)
    }

    /**
     * fork: the page's group of libraries as a chip on Collections and Read lists too (Series and Books have it in
     * their filters); removing it clears it for every tab
     */
    @Composable
    private fun groupChip(vm: LibraryViewModel): AppliedFilter? =
        if (vm.libraryGroup.collectAsState().value.isEmpty()) null
        else AppliedFilter(vm.libraryGroupName, vm::clearLibraryGroup)

    @Composable
    private fun CollectionsTab(collectionsTabState: LibraryCollectionsTabState, groupChip: AppliedFilter?) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(collectionsTabState) { collectionsTabState.initialize() }
        DisposableEffect(collectionsTabState) {
            collectionsTabState.startKomgaEventHandler()
            onDispose { collectionsTabState.stopKomgaEventHandler() }
        }

        when (val state = collectionsTabState.state.collectAsState().value) {
            Uninitialized -> LoadingMaxSizeIndicator()
            is Error -> ErrorContent(
                exception = state.exception,
                onReload = collectionsTabState::reload
            )

            else -> {
                val loading = state is Loading
                LibraryCollectionsContent(
                    collections = collectionsTabState.collections,
                    collectionsTotalCount = collectionsTabState.totalCollections,
                    onCollectionClick = { navigator push CollectionScreen(it) },
                    onCollectionDelete = collectionsTabState::onCollectionDelete,
                    isLoading = loading,

                    totalPages = collectionsTabState.totalPages,
                    currentPage = collectionsTabState.currentPage,
                    pageSize = collectionsTabState.pageSize,
                    onPageChange = collectionsTabState::onPageChange,
                    onPageSizeChange = collectionsTabState::onPageSizeChange,

                    minSize = screenCardWidth(collectionsTabState.cardWidth.collectAsState().value),
                    groupChip = groupChip,
                )

            }
        }

    }

    @Composable
    private fun ReadListsTab(readListTabState: LibraryReadListsTabState, groupChip: AppliedFilter?) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(readListTabState) { readListTabState.initialize() }
        DisposableEffect(readListTabState) {
            readListTabState.startKomgaEventHandler()
            onDispose { readListTabState.stopKomgaEventHandler() }
        }

        when (val state = readListTabState.state.collectAsState().value) {
            Uninitialized -> LoadingMaxSizeIndicator()
            is Error -> ErrorContent(state.exception, onReload = readListTabState::reload)
            else -> {
                val loading = state is Loading
                LibraryReadListsContent(
                    readLists = readListTabState.readLists,
                    readListsTotalCount = readListTabState.totalReadLists,
                    onReadListClick = { navigator push ReadListScreen(it) },
                    onReadListDelete = readListTabState::onReadListDelete,
                    isLoading = loading,

                    totalPages = readListTabState.totalPages,
                    currentPage = readListTabState.currentPage,
                    pageSize = readListTabState.pageSize,
                    onPageChange = readListTabState::onPageChange,
                    onPageSizeChange = readListTabState::onPageSizeChange,

                    minSize = screenCardWidth(readListTabState.cardWidth.collectAsState().value),
                    groupChip = groupChip,
                )
            }
        }
    }

}

/** What the header's search box and Filters button act on (Series and Books tabs only). */
class BrowseHeaderSearch(
    val term: String,
    val onTermChange: (String) -> Unit,
    val placeholder: String,
    val filterCount: Int,
    val onFiltersClick: () -> Unit,
)

@Composable
private fun SeriesFiltersSheet(
    state: LibrarySeriesTabState,
    appliedCount: Int,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val total = state.totalSeriesCount
    val endless = LocalEndlessScroll.current
    BrowseFiltersSheet(
        resultLabel = pluralStringResource(Res.plurals.browse_show_series, total, total),
        appliedCount = appliedCount,
        onReset = onReset,
        onDismiss = onDismiss,
    ) { fieldWidth ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SeriesFilterContent(
                state.filterState, onDismiss, inSheet = true, fieldWidth = fieldWidth,
                sortOptions = browseSeriesSorts(),
            )
            // page size only matters with page numbers (endless scroll off)
            if (!endless) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.sort_filter_per_page))
                Spacer(Modifier.width(12.dp))
                PageSizeSelectionDropdown(state.pageLoadSize.collectAsState().value, state::onPageSizeChange)
            }
        }
    }
}

@Composable
private fun BooksFiltersSheet(
    state: SeriesBooksState,
    appliedCount: Int,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val data = (state.state.collectAsState().value as? LoadState.Success<SeriesBooksState.BooksData>)?.value
    val total = data?.totalBooks ?: 0
    val endless = LocalEndlessScroll.current
    BrowseFiltersSheet(
        resultLabel = pluralStringResource(Res.plurals.browse_show_books, total, total),
        appliedCount = appliedCount,
        onReset = onReset,
        onDismiss = onDismiss,
    ) { _ ->
        BookFilterFields(
            filterState = state.filterState,
            pageSize = if (endless) null else data?.pageSize,
            onPageSizeChange = state::onBookPageSizeChange,
            layout = data?.layout,
            onLayoutChange = state::onBookLayoutChange,
            sortOptions = browseBookSorts(),
        )
    }
}

/** What the search box needs for its icon and "Search books". */
private val SEARCH_BOX_LEAST = 140.dp

/**
 * fork: the search box, up to 320 dp wide; where the row leaves it too little to read what it is for, [icon] instead,
 * which opens the box below the row (24 Dec: a phone on its side showed "..").
 */
@Composable
internal fun SearchBoxOrIcon(
    search: BrowseHeaderSearch,
    onSqueezed: (Boolean) -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.widthIn(max = 320.dp)) {
        val squeezed = maxWidth < SEARCH_BOX_LEAST
        SideEffect { onSqueezed(squeezed) }
        if (squeezed) icon()
        else BrowseSearchField(
            term = search.term,
            onTermChange = search.onTermChange,
            placeholder = search.placeholder,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun LibraryToolBar(
    search: BrowseHeaderSearch? = null,
    libraryIds: List<KomgaLibraryId>,
    currentTab: LibraryTab,
    collectionsCount: Int,
    readListsCount: Int,
    onBrowseClick: () -> Unit,
    onBooksClick: () -> Unit,
    onCollectionsClick: () -> Unit,
    onReadListsClick: () -> Unit,
    libraryActions: LibraryMenuActions,
) {

    // fork: a real "Browse" title like Home's, the Series | Books chips, and the library pill on the right
    // (phones: title and pill on the first row like Home, chips with search and filters below). The pill is there in
    // both modes: normally it changes Home's library too, with "Separate library selectors" only Browse's.
    val select = LocalSelectLibraries.current
    val page = LocalPageLayout.current
    val pill: @Composable () -> Unit = {
        if (select != null) LibraryPill(chosen = libraryIds, onSelect = select, actions = libraryActions)
    }
    // fork (10 Dec): a size up (28 sp) on a wide screen's one-row header, as on Home
    val title: @Composable (TextStyle) -> Unit = { style ->
        // fork: opened from a series or book (its library pill, or a tap on a genre, tag or person), a back arrow
        // returns there; Browse opened from the bottom bar has nowhere to go back to and shows none
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.offset(x = (-12).dp)) { ScreenBackButton() }
            Text(
                stringResource(Res.string.browse_title),
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val chips: @Composable (Modifier) -> Unit = { modifier ->
        LibraryTabChips(
            currentTab = currentTab,
            collectionsCount = collectionsCount,
            readListsCount = readListsCount,
            onBrowseClick = onBrowseClick,
            onBooksClick = onBooksClick,
            onCollectionsClick = onCollectionsClick,
            onReadListsClick = onReadListsClick,
            modifier = modifier,
        )
    }
    val padding = Modifier.fillMaxWidth().padding(start = page.margin, end = page.margin, top = 6.dp, bottom = 6.dp)
    // fork: phones, and any header narrower than 840 dp (a 7" tablet, where the chips, search box, Filters and pill
    // shared one row and the search box showed no text), use two rows
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (LocalWindowWidth.current == COMPACT || maxWidth < TWO_ROW_HEADER_BELOW) {
        // phones: title and library pill on the first row, as on Home; the chips (they scroll sideways) share the
        // second row with search and filters as two icons; the magnifier opens a search row under them
        var searchOpen by rememberSaveable { mutableStateOf(false) }
        val showSearch = search != null && (searchOpen || search.term.isNotEmpty())
        Column(padding) {
            // fork: the bud at the right end of the title row, as on Home (the user, 10 Dec)
            BudTitleRow(Modifier.fillMaxWidth(), endInset = 0.dp, end = { pill() }) {
                title(MaterialTheme.typography.headlineSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                chips(Modifier.weight(1f))
                if (search != null) {
                    BrowseSearchIconButton(active = showSearch) {
                        if (showSearch) {
                            searchOpen = false
                            search.onTermChange("")
                        } else searchOpen = true
                    }
                    FiltersButton(search.filterCount, search.onFiltersClick, iconOnly = true)
                }
            }
            if (showSearch) {
                BrowseSearchField(
                    term = search.term,
                    onTermChange = search.onTermChange,
                    placeholder = search.placeholder,
                    autoFocus = searchOpen && search.term.isEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    } else BoxWithConstraints(padding) {
        // fork: a wide row gives the search box its full 320 dp; sharing the leftover with the chips (weight) left
        // the half it couldn't use empty at the end of the row. Narrower rows share, so the chips aren't cut off.
        val wideRow = maxWidth >= 1000.dp
        // fork: with Collections / Read lists too, a narrower row (phone on its side, tablet portrait) cut the chips
        // off ("Collectio…"); there search and filters are the phone's two icons and the search box opens below
        val iconSearch = !wideRow && (collectionsCount > 0 || readListsCount > 0)
        var searchOpen by rememberSaveable { mutableStateOf(false) }
        // the library's name can leave the box too little
        var squeezed by remember { mutableStateOf(false) }
        val showSearch = search != null && (iconSearch || squeezed) && (searchOpen || search.term.isNotEmpty())
        val searchIcon: @Composable (BrowseHeaderSearch) -> Unit = {
            BrowseSearchIconButton(active = showSearch) {
                if (showSearch) {
                    searchOpen = false
                    it.onTermChange("")
                } else searchOpen = true
            }
        }
        val searchAndPill: @Composable RowScope.() -> Unit = {
            if (search != null && iconSearch) {
                searchIcon(search)
                FiltersButton(search.filterCount, search.onFiltersClick, iconOnly = true)
            } else if (search != null) {
                SearchBoxOrIcon(
                    search, onSqueezed = { squeezed = it }, icon = { searchIcon(search) },
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(10.dp))
                FiltersButton(search.filterCount, search.onFiltersClick)
            }
            Spacer(Modifier.width(10.dp))
            pill()
        }
        Column {
            // fork: the bud at the right end of the row, as on Home (the user, 10 Dec): the title and chips on its
            // left, search, filters and the library pill on its right
            BudTitleRow(
                Modifier.fillMaxWidth(),
                endInset = 0.dp,
                end = { searchAndPill() },
            ) {
                title(MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.width(10.dp))
                chips(Modifier.weight(1f, fill = false))
            }
            if (showSearch) {
                BrowseSearchField(
                    term = search.term,
                    onTermChange = search.onTermChange,
                    placeholder = search.placeholder,
                    autoFocus = searchOpen && search.term.isEmpty(),
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
    }
}

@Composable
private fun LibraryTabChips(
    currentTab: LibraryTab,
    collectionsCount: Int,
    readListsCount: Int,
    onBrowseClick: () -> Unit,
    onBooksClick: () -> Unit,
    onCollectionsClick: () -> Unit,
    onReadListsClick: () -> Unit,
    modifier: Modifier,
) {
    val chipColors = AppFilterChipDefaults.filterChipColors()
    val row = rememberLazyListState()
    LazyRow(
        state = row,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.draggedByMouse(row),
    ) {

        // fixed Series | Books switch, then collections and read lists when the library has any
        item {
            FilterChip(
                onClick = onBrowseClick,
                selected = currentTab == SERIES,
                label = { Text(stringResource(Res.string.library_tab_series)) },
                colors = chipColors,
                border = null,
            )
        }
        item {
            FilterChip(
                onClick = onBooksClick,
                selected = currentTab == BOOKS,
                label = { Text(stringResource(Res.string.library_tab_books)) },
                colors = chipColors,
                border = null,
            )
        }

        if (collectionsCount > 0)
            item {
                FilterChip(
                    onClick = onCollectionsClick,
                    selected = currentTab == COLLECTIONS,
                    label = { Text(stringResource(Res.string.library_tab_collections)) },
                    colors = chipColors,
                    border = null,
                )
            }

        if (readListsCount > 0)
            item {
                FilterChip(
                    onClick = onReadListsClick,
                    selected = currentTab == READ_LISTS,
                    label = { Text(stringResource(Res.string.library_tab_readlists)) },
                    colors = chipColors,
                    border = null,
                )
            }

    }
}


data class SeriesScreenFilter(
    val publicationStatus: List<KomgaSeriesStatus>? = null,
    val ageRating: List<Int>? = null,
    val language: List<String>? = null,
    val publisher: List<String>? = null,
    val genres: List<String>? = null,
    val tags: List<String>? = null,
    val authors: List<KomgaAuthor>? = null,
    /**
     * fork: only these libraries (a server's, a folder of libraries', or this device's), named [librariesName] on
     * Browse's filter chip; Browse then opens on all libraries ([browseScreen]).
     */
    val libraries: List<KomgaLibraryId>? = null,
    val librariesName: String? = null,
)

/**
 * fork: Browse for a tap on a series or book page: [libraryId]'s library, or all libraries when [filter] names a group
 * of libraries (a server, a folder of libraries, this device), the filter then narrowing it to them.
 */
fun browseScreen(libraryId: KomgaLibraryId?, filter: SeriesScreenFilter? = null) =
    LibraryScreen(if (filter?.libraries.isNullOrEmpty()) libraryId else null, filter)

/** fork: Browse on [ids]' libraries (none named: all of them). */
fun libraryScreen(ids: List<KomgaLibraryId>) =
    if (ids.size == 1) LibraryScreen(ids.single()) else LibraryScreen(severalLibraries = ids)
