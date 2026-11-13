// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.LocalEndlessScroll
import snd.komelia.ui.common.components.LoadMoreOnScroll
import snd.komelia.ui.series.view.BooksBulkActionsToolbar
import snd.komelia.ui.common.menus.bulk.BottomPopupBulkActionsPanel
import snd.komelia.ui.common.menus.bulk.BooksBulkActionsContent
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalDataSourceKey
import androidx.compose.foundation.layout.Arrangement
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_label
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.LocalWindowWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.theme.LocalPageLayout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.browse_title
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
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
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalReloadEvents
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.ReloadableScreen
import snd.komelia.ui.collection.CollectionScreen
import snd.komelia.ui.common.components.AppFilterChipDefaults
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.errorMessage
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
import snd.komelia.ui.series.view.SeriesBooksContent
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.reader.readerScreen
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.padding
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
    private val seriesFilter: SeriesScreenFilter? = null
) : ReloadableScreen {

    override val key: ScreenKey = "${libraryId}_${seriesFilter.hashCode()}"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel("${libraryId?.value}:${LocalDataSourceKey.current}") { viewModelFactory.getLibraryViewModel(libraryId) }
        val reloadEvents = LocalReloadEvents.current

        LaunchedEffect(vm) {
            vm.initialize(seriesFilter)
            reloadEvents.collect { vm.reload() }
        }
        DisposableEffect(vm) {
            vm.startKomgaEventHandler()
            onDispose { vm.stopKomgaEventHandler() }
        }

        ScreenPullToRefreshBox(screenState = vm.state, onRefresh = vm::reload) {
            when (val state = vm.state.collectAsState().value) {
                is Error -> ErrorContent(message = errorMessage(state.exception, "Unknown Error"), onReload = vm::reload)
                Uninitialized, Loading, is Success -> {
                    Column {
                        if (vm.showToolbar.collectAsState().value) {
                            LibraryToolBar(
                                library = vm.library.collectAsState().value,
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

                        when (vm.currentTab) {
                            // the library's actions (scan, refresh metadata, ...) live only in the libraries drawer
                            SERIES -> BrowseTab(seriesTabState = vm.seriesTabState)
                            BOOKS -> BooksTab(
                                booksState = vm.booksTabState,
                                cardWidth = vm.cardWidth.collectAsState().value,
                            )

                            COLLECTIONS -> CollectionsTab(vm.collectionsTabState)
                            READ_LISTS -> ReadListsTab(vm.readListsTabState)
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
    ) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(seriesTabState) { seriesTabState.initialize(seriesFilter) }
        DisposableEffect(seriesTabState) {
            seriesTabState.startKomgaEventHandler()
            onDispose { seriesTabState.stopKomgaEventHandler() }
        }

        when (val state = seriesTabState.state.collectAsState().value) {
            is Error -> ErrorContent(
                message = errorMessage(state.exception, "Unknown Error"),
                onReload = seriesTabState::reload
            )

            else -> {
                val loading = state is Loading || state is Uninitialized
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
                    pageSize = seriesTabState.pageLoadSize.collectAsState().value,
                    onPageSizeChange = seriesTabState::onPageSizeChange,
                    onPageChange = seriesTabState::onPageChange,

                    minSize = seriesTabState.cardWidth.collectAsState().value,
                    onLoadMore = if (LocalEndlessScroll.current) seriesTabState::loadMore else null,
                )
            }
        }
    }

    @Composable
    private fun BooksTab(
        booksState: SeriesBooksState,
        cardWidth: Dp,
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
            ErrorContent(message = errorMessage(loadState.exception, "Unknown Error"), onReload = {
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
        if (booksData != null && (width == COMPACT || width == MEDIUM) && booksData.selectedBooks.isNotEmpty()) {
            BottomPopupBulkActionsPanel {
                BooksBulkActionsContent(
                    books = booksData.selectedBooks,
                    actions = booksState.bookBulkMenuActions(),
                    compact = true,
                )
            }
        }
        val endlessScroll = LocalEndlessScroll.current
        LazyVerticalGrid(
            state = scrollState,
            columns = GridCells.Adaptive(cardWidth),
            horizontalArrangement = Arrangement.spacedBy(15.dp),
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            SeriesBooksContent(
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
            )
        }
        if (endlessScroll) LoadMoreOnScroll(scrollState, booksState::loadMore)
    }

    @Composable
    private fun CollectionsTab(collectionsTabState: LibraryCollectionsTabState) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(collectionsTabState) { collectionsTabState.initialize() }
        DisposableEffect(collectionsTabState) {
            collectionsTabState.startKomgaEventHandler()
            onDispose { collectionsTabState.stopKomgaEventHandler() }
        }

        when (val state = collectionsTabState.state.collectAsState().value) {
            Uninitialized -> LoadingMaxSizeIndicator()
            is Error -> ErrorContent(
                message = errorMessage(state.exception, "Unknown Error"),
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

                    minSize = collectionsTabState.cardWidth.collectAsState().value
                )

            }
        }

    }

    @Composable
    private fun ReadListsTab(readListTabState: LibraryReadListsTabState) {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(readListTabState) { readListTabState.initialize() }
        DisposableEffect(readListTabState) {
            readListTabState.startKomgaEventHandler()
            onDispose { readListTabState.stopKomgaEventHandler() }
        }

        when (val state = readListTabState.state.collectAsState().value) {
            Uninitialized -> LoadingMaxSizeIndicator()
            is Error -> Text("Error")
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

                    minSize = readListTabState.cardWidth.collectAsState().value
                )
            }
        }
    }

}

@Composable
fun LibraryToolBar(
    library: KomgaLibrary?,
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
    // (phones: title and pill on the first row, chips below). With the experimental "Library button only on
    // Home" Browse has no pill and follows Home's library.
    val select = LocalSelectLibrary.current
    val page = LocalPageLayout.current
    val pill: @Composable () -> Unit = {
        if (select != null && !LocalLibraryButtonHomeOnly.current) {
            LibraryPill(libraryId = library?.id, onSelect = select, actions = libraryActions)
        }
    }
    val title: @Composable () -> Unit = {
        Text(
            stringResource(Res.string.browse_title),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            modifier = Modifier.padding(end = 16.dp),
        )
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
    if (LocalWindowWidth.current == COMPACT) {
        Column(padding) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                title()
                Spacer(Modifier.weight(1f))
                pill()
            }
            chips(Modifier.fillMaxWidth())
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = padding) {
            title()
            chips(Modifier.weight(1f))
            pill()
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
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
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
)