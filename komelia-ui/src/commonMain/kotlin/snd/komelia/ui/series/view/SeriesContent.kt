// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import snd.komelia.ui.common.cards.coverGridCells
import snd.komelia.ui.common.cards.screenCardWidth
import androidx.compose.ui.unit.Dp
import snd.komelia.ui.common.canEdit
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import snd.komelia.ui.common.cards.CoverElevation
import snd.komelia.ui.common.cards.CoverShape
import snd.komelia.ui.theme.LocalPageLayout
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.series.SeriesViewModel
import snd.komelia.ui.common.components.ScreenBackButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_author_penciller
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_author_writers
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_genres
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_links
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_publisher
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_tab_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_tab_collections
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.model.BooksLayout
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalKomfIntegration
import snd.komelia.ui.LocalKomfMangaBakaIntegration
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.collection.SeriesCollectionsContent
import snd.komelia.ui.collection.SeriesCollectionsState
import snd.komelia.ui.common.TagList
import snd.komelia.ui.common.components.AppFilterChipDefaults
import snd.komelia.ui.common.components.DescriptionChips
import snd.komelia.ui.common.components.LabeledEntry
import snd.komelia.ui.common.components.LabeledEntry.Companion.stringEntry
import snd.komelia.ui.common.images.SeriesThumbnail
import snd.komelia.ui.common.menus.SeriesActionsMenu
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.common.menus.bulk.BooksBulkActionsContent
import snd.komelia.ui.common.menus.bulk.BottomPopupBulkActionsPanel
import snd.komelia.ui.dialogs.komf.identify.KomfIdentifyDialog
import snd.komelia.ui.dialogs.komf.mangabaka.KomfMangaBakaLinkDialog
import snd.komelia.ui.dialogs.komf.mangabaka.KomfMangaBakaUnlinkDialog
import snd.komelia.ui.dialogs.komf.reset.KomfResetSeriesMetadataDialog
import snd.komelia.ui.dialogs.series.edit.SeriesEditDialog
import snd.komelia.ui.icons.AppIcons
import snd.komelia.ui.icons.outlined.ChevronForward
import snd.komelia.ui.icons.outlined.LinkedServices
import snd.komelia.ui.icons.outlined.NewsStand
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.platform.VerticalScrollbarWithFullSpans
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.platform.cursorForHand
import snd.komelia.ui.series.SeriesBooksState
import snd.komelia.ui.series.SeriesBooksState.BooksData
import snd.komelia.ui.series.SeriesViewModel.SeriesTab
import snd.komelia.ui.series.mangabaka.MangaBakaSeriesContent
import snd.komelia.ui.series.mangabaka.state.MangaBakaMetadataState
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.library.KomgaLibrary
import kotlin.math.max

@Composable
fun SeriesContent(
    series: KomeliaSeries?,
    mangaBaka: MangaBakaMetadataState?,
    library: KomgaLibrary?,
    onLibraryClick: (KomgaLibrary) -> Unit,
    seriesMenuActions: SeriesMenuActions,
    downloadedBooksCount: Int?,
    nextRead: SeriesViewModel.NextRead?,
    onRefreshNextRead: suspend () -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    currentTab: SeriesTab,
    onTabChange: (SeriesTab) -> Unit,

    booksState: SeriesBooksState,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,

    collectionsState: SeriesCollectionsState,
    onCollectionClick: (KomgaCollection) -> Unit,
    onSeriesClick: (KomeliaSeries) -> Unit,
) {
    val windowWidth = LocalWindowWidth.current
    // fork: the screen's page margin (16 / 24 / 32dp)
    val contentPadding = Modifier.padding(horizontal = LocalPageLayout.current.margin)
    val gridMinWidth = screenCardWidth(booksState.cardWidth.collectAsState().value)
    val width = LocalWindowWidth.current
    val booksLoadState = booksState.state.collectAsState().value
    val bookMenuActions = remember { booksState.bookMenuActions() }

    val booksData = remember(booksLoadState) {
        if (booksLoadState is LoadState.Success<BooksData>) booksLoadState.value
        else BooksData()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (series?.mangaBakaMetadata == null || windowWidth == EXPANDED || windowWidth == FULL) {
            if (booksData.selectionMode) {
                BooksBulkActionsToolbar(
                    onCancel = { booksState.setSelectionMode(false) },
                    books = booksData.books,
                    actions = booksState.bookBulkMenuActions(),
                    selectedBooks = booksData.selectedBooks,
                    onBookSelect = booksState::onBookSelect
                )
            } else SeriesToolBar(
                series = series,
                library = library,
                onLibraryClick = onLibraryClick,
                mangaBaka = mangaBaka,
                seriesMenuActions = seriesMenuActions,
            )
        }

        val scrollState = rememberLazyGridState()

        Box {
            LazyVerticalGrid(
                state = scrollState,
                columns = coverGridCells(gridMinWidth),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                modifier = contentPadding,
            ) {

                if (series != null && library != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (mangaBaka != null) {
                            Column {
                                MangaBakaSeriesContent(
                                    series = series,
                                    actions = seriesMenuActions,
                                    library = library,
                                    mangaBakaState = mangaBaka,
                                    onLibraryClick = onLibraryClick
                                )
                                SeriesReadButton(
                                    nextRead = nextRead,
                                    onRefresh = onRefreshNextRead,
                                    onRead = onBookReadClick,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                                // same "x of y downloaded" + download/delete buttons as the regular series header
                                SeriesDownloadControls(
                                    series = series,
                                    actions = seriesMenuActions,
                                    downloadedBooksCount = downloadedBooksCount,
                                    unavailable = series.deleted || library.unavailable,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                )
                            }
                        } else {
                            Series(
                                series = series,
                                library = library,
                                onLibraryClick = onLibraryClick,
                                onFilterClick = onFilterClick,
                                seriesMenuActions = seriesMenuActions,
                                downloadedBooksCount = downloadedBooksCount,
                                nextRead = nextRead,
                                onRefreshNextRead = onRefreshNextRead,
                                onRead = onBookReadClick,
                            )
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TabRow(
                            currentTab = currentTab,
                            onTabChange = onTabChange,
                            showCollectionsTab = collectionsState.collections.isNotEmpty() && !booksData.selectionMode
                        )
                    }

                    when (currentTab) {
                        SeriesTab.BOOKS -> seriesBooksContent(
                            series = series,
                            onBookClick = onBookClick,
                            onBookReadClick = onBookReadClick,
                            scrollState = scrollState,
                            booksLoadState = booksLoadState,
                            onBooksLayoutChange = booksState::onBookLayoutChange,
                            onBooksPageSizeChange = booksState::onBookPageSizeChange,
                            onPageChange = booksState::onPageChange,
                            onBookSelect = booksState::onBookSelect,
                            booksFilterState = booksState.filterState,
                            bookContextMenuActions = bookMenuActions,
                            upNextBookId = nextRead?.takeIf { it.kind != SeriesViewModel.NextRead.Kind.AGAIN }?.book
                                ?.id,
                            upNextReading = nextRead?.kind == SeriesViewModel.NextRead.Kind.CONTINUE,
                        )

                        SeriesTab.COLLECTIONS -> item(span = { GridItemSpan(maxLineSpan) }) {
                            SeriesCollectionsContent(
                                collections = collectionsState.collections,
                                onCollectionClick = onCollectionClick,
                                onSeriesClick = onSeriesClick,
                                cardWidth = screenCardWidth(collectionsState.cardWidth.collectAsState().value)
                            )
                        }
                    }
                }

            }

            val gridFullSpansCount = remember(currentTab, booksLoadState) {
                if (currentTab == SeriesTab.COLLECTIONS) return@remember 3

                val fullSpans = when (booksLoadState) {
                    is LoadState.Success<BooksData> -> if (booksLoadState.value.totalPages > 1) 4 else 3
                    else -> 2
                }
                when (booksData.layout) {
                    BooksLayout.GRID -> fullSpans
                    BooksLayout.LIST -> fullSpans + booksData.books.size
                }
            }
            VerticalScrollbarWithFullSpans(
                scrollState = scrollState,
                modifier = Modifier.align(Alignment.CenterEnd),
                fullSpanLines = gridFullSpansCount,
            )
        }
    }

    val narrow = width == COMPACT || width == MEDIUM
    if (currentTab == SeriesTab.BOOKS && narrow && booksData.selectedBooks.isNotEmpty()) {
        BottomPopupBulkActionsPanel {
            BooksBulkActionsContent(
                books = booksData.selectedBooks,
                actions = booksState.bookBulkMenuActions(),
                compact = true
            )
        }
    }
}

@Composable
fun SeriesToolBar(
    series: KomeliaSeries?,
    library: KomgaLibrary?,
    onLibraryClick: (KomgaLibrary) -> Unit,
    mangaBaka: MangaBakaMetadataState?,
    seriesMenuActions: SeriesMenuActions,
) {
    if (series == null || library == null) return
    FlowRow(
        modifier = Modifier.padding(start = 10.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        ScreenBackButton()
        val mangaBaka = mangaBaka?.titleState
        if (mangaBaka != null) {
            Row(
                modifier = Modifier
                    .clickable(onClick = { onLibraryClick(library) })
                    .pointerHoverIcon(PointerIcon.Hand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val tintColor = MaterialTheme.colorScheme.primary.copy(alpha = .6f)
                Icon(
                    imageVector = AppIcons.Outlined.NewsStand,
                    contentDescription = null,
                    tint = tintColor
                )
                Text(
                    library.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = tintColor
                )
                Icon(
                    imageVector = AppIcons.Outlined.ChevronForward,
                    contentDescription = null,
                    tint = tintColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.widthIn(5.dp))

            SelectionContainer {
                Text(
                    mangaBaka.mainTitle.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, false)
                )
            }
        } else {
            SelectionContainer {
                Text(
                    series.metadata.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, false)
                )
            }
        }

        SeriesActionMenuButton(series, seriesMenuActions)
        SeriesEditDialogButton(series)
        KomfSeriesActionsButton(series)
    }
}

@Composable
fun SeriesActionMenuButton(
    series: KomeliaSeries,
    seriesMenuActions: SeriesMenuActions
) {
    Box {
        var expandActions by remember { mutableStateOf(false) }
        IconButton(onClick = { expandActions = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = null)
        }

        SeriesActionsMenu(
            series = series,
            actions = seriesMenuActions,
            expanded = expandActions,
            showEditOption = false,
            showDownloadOption = true,
            onDismissRequest = { expandActions = false },
        )
    }
}

@Composable
fun SeriesEditDialogButton(series: KomeliaSeries) {
    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    var showEditDialog by remember { mutableStateOf(false) }
    if (canEdit(series.libraryId)) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            state = rememberTooltipState(),
            tooltip = { PlainTooltip { Text(stringResource(Res.string.series_edit)) } }
        ) {
            IconButton(onClick = { showEditDialog = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = null)
            }
        }
    }
    if (showEditDialog)
        SeriesEditDialog(series = series, onDismissRequest = { showEditDialog = false })

}

@Composable
fun KomfSeriesActionsButton(series: KomeliaSeries) {
    val komfIntegration = LocalKomfIntegration.current.collectAsState(false)
    if (!komfIntegration.value) return

    var showDropdown by remember { mutableStateOf(false) }
    var showKomfDialog by remember { mutableStateOf(false) }
    if (showKomfDialog) {
        KomfIdentifyDialog(
            series = series,
            onDismissRequest = {
                showKomfDialog = false
                showDropdown = false
            }
        )
    }

    var showKomfResetDialog by remember { mutableStateOf(false) }
    if (showKomfResetDialog) {
        KomfResetSeriesMetadataDialog(
            series = series,
            onDismissRequest = {
                showKomfResetDialog = false
                showDropdown = false
            }
        )
    }

    var showMangaBakaLinkDialog by remember { mutableStateOf(false) }
    if (showMangaBakaLinkDialog) {
        KomfMangaBakaLinkDialog(
            series = series,
            onDismissRequest = {
                showMangaBakaLinkDialog = false
                showDropdown = false
            }
        )
    }
    var showMangaBakaUnlinkDialog by remember { mutableStateOf(false) }
    if (showMangaBakaUnlinkDialog) {
        KomfMangaBakaUnlinkDialog(
            series = series,
            onDismissRequest = {
                showMangaBakaUnlinkDialog = false
                showDropdown = false
            }
        )
    }
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = rememberTooltipState(),
        tooltip = { PlainTooltip { Text("Komf Actions") } }
    ) {
        IconButton(onClick = { showDropdown = true }) {
            Icon(AppIcons.Outlined.LinkedServices, contentDescription = null)
        }

        DropdownMenu(
            expanded = showDropdown,
            onDismissRequest = { showDropdown = false }
        ) {
            val komfMangaBakaIntegration = LocalKomfMangaBakaIntegration.current.collectAsState(false).value

            if (series.mangaBakaMetadata == null) {
                DropdownMenuItem(
                    text = { Text("Identify") },
                    onClick = { showKomfDialog = true },
                )

                if (komfMangaBakaIntegration) {
                    DropdownMenuItem(
                        text = { Text("Link MangaBaka series") },
                        onClick = { showMangaBakaLinkDialog = true },
                    )
                }

                DropdownMenuItem(
                    text = { Text("Reset Metadata") },
                    onClick = { showKomfResetDialog = true },
                )
            } else if (komfMangaBakaIntegration) {
                DropdownMenuItem(
                    text = { Text("Link MangaBaka series") },
                    onClick = { showMangaBakaLinkDialog = true },
                )

                DropdownMenuItem(
                    text = { Text("Unlink MangaBaka Series") },
                    onClick = { showMangaBakaUnlinkDialog = true },
                )
            }
        }
    }
}

/**
 * fork: the series header, laid out for the screen. Wide: the name as a heading beside the cover, the description held
 * to a reading width with publisher, genres and people beside it. Tablet portrait: the same with the details below.
 * Phone: a smaller cover beside the name, then the buttons and description full width.
 */
@Composable
fun Series(
    series: KomeliaSeries,
    library: KomgaLibrary,
    onLibraryClick: (KomgaLibrary) -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    seriesMenuActions: SeriesMenuActions,
    downloadedBooksCount: Int?,
    nextRead: SeriesViewModel.NextRead?,
    onRefreshNextRead: suspend () -> Unit,
    onRead: (KomeliaBook, Boolean) -> Unit,
) {
    val width = LocalWindowWidth.current
    val page = LocalPageLayout.current
    val compact = width == COMPACT
    val wide = page.wide

    val cover: @Composable (Dp) -> Unit = { coverWidth ->
        Box(
            Modifier.width(coverWidth).aspectRatio(0.703f)
                .shadow(CoverElevation * 2, CoverShape)
                .clip(CoverShape)
        ) {
            SeriesThumbnail(
                seriesId = series.id,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
    val title: @Composable () -> Unit = {
        Text(
            series.metadata.title,
            style = when {
                compact -> MaterialTheme.typography.headlineSmall
                wide -> MaterialTheme.typography.displaySmall
                else -> MaterialTheme.typography.headlineLarge
            },
        )
    }
    val chips: @Composable () -> Unit = {
        SeriesDescriptionRow(
            library = library,
            onLibraryClick = onLibraryClick,
            releaseDate = series.booksMetadata.releaseDate,
            status = series.metadata.status,
            ageRating = series.metadata.ageRating,
            language = series.metadata.language,
            readingDirection = series.metadata.readingDirection,
            deleted = series.deleted || library.unavailable,
            alternateTitles = series.metadata.alternateTitles,
            onFilterClick = onFilterClick,
            modifier = Modifier,
        )
    }
    val actions: @Composable () -> Unit = {
        // the main action: read (start / continue / again), above the download controls
        SeriesReadButton(nextRead = nextRead, onRefresh = onRefreshNextRead, onRead = onRead)
        SeriesDownloadControls(
            series = series,
            actions = seriesMenuActions,
            downloadedBooksCount = downloadedBooksCount,
            unavailable = series.deleted || library.unavailable,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
    val summary: @Composable () -> Unit = {
        Box(Modifier.widthIn(max = page.readingWidth)) {
            SeriesSummary(
                seriesSummary = series.metadata.summary,
                bookSummary = series.booksMetadata.summary,
                bookSummaryNumber = series.booksMetadata.summaryNumber,
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                cover(112.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    title()
                    chips()
                }
            }
            Column { actions() }
            summary()
            SeriesChipTags(series, onFilterClick)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 32.dp else 24.dp)) {
                cover(if (wide) 230.dp else 190.dp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    title()
                    chips()
                    Column(Modifier.padding(top = 4.dp)) { actions() }
                    if (wide) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            Box(Modifier.weight(1.4f, fill = false)) { summary() }
                            Box(Modifier.weight(1f)) { SeriesChipTags(series, onFilterClick) }
                        }
                    } else {
                        Box(Modifier.padding(top = 8.dp)) { summary() }
                    }
                }
            }
            if (!wide) SeriesChipTags(series, onFilterClick)
        }
    }
}

@Composable
fun SeriesChipTags(
    series: KomeliaSeries,
    onFilterClick: (SeriesScreenFilter) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (series.metadata.publisher.isNotBlank()) {
            DescriptionChips(
                label = stringResource(Res.string.series_publisher),
                chipValue = stringEntry(series.metadata.publisher),
                onClick = { onFilterClick(SeriesScreenFilter(publisher = listOf(it))) },
            )
        }

        DescriptionChips(
            label = stringResource(Res.string.series_genres),
            chipValues = series.metadata.genres.map { stringEntry(it) },
            onChipClick = { onFilterClick(SeriesScreenFilter(genres = listOf(it))) },
        )

        TagList(
            tags = series.metadata.tags,
            secondaryTags = series.booksMetadata.tags,
            onTagClick = { onFilterClick(SeriesScreenFilter(tags = listOf(it))) },
        )

        val uriHandler = LocalUriHandler.current
        DescriptionChips(
            label = stringResource(Res.string.series_links),
            chipValues = series.metadata.links.map { LabeledEntry(it, it.label) },
            onChipClick = { entry -> uriHandler.openUri(entry.url) },
            icon = Icons.Default.Link,
        )

        Spacer(Modifier.height(2.dp))

        series.booksMetadata.authors
            .filter { it.role == "writer" }
            .groupBy { it.role }
            .forEach { (_, author) ->
                DescriptionChips(
                    label = stringResource(Res.string.series_author_writers),
                    chipValues = author.map { LabeledEntry(it, it.name) },
                    onChipClick = { onFilterClick(SeriesScreenFilter(authors = listOf(it))) },
                    modifier = Modifier.cursorForHand()
                )
            }

        series.booksMetadata.authors
            .filter { it.role == "penciller" }
            .groupBy { it.role }
            .forEach { (_, author) ->
                DescriptionChips(
                    label = stringResource(Res.string.series_author_penciller),
                    chipValues = author.map { LabeledEntry(it, it.name) },
                    onChipClick = { onFilterClick(SeriesScreenFilter(authors = listOf(it))) },
                    modifier = Modifier.cursorForHand()
                )
            }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun TabRow(
    currentTab: SeriesTab,
    onTabChange: (SeriesTab) -> Unit,
    showCollectionsTab: Boolean,
) {
    val chipColors = AppFilterChipDefaults.filterChipColors()
    Column {
        AnimatedVisibility(showCollectionsTab) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.clickable { onTabChange(SeriesTab.BOOKS) }) {

                }
                FilterChip(
                    onClick = { onTabChange(SeriesTab.BOOKS) },
                    selected = currentTab == SeriesTab.BOOKS,
                    label = { Text(stringResource(Res.string.series_tab_books)) },
                    colors = chipColors,
                    border = null,
                )
                FilterChip(
                    onClick = { onTabChange(SeriesTab.COLLECTIONS) },
                    selected = currentTab == SeriesTab.COLLECTIONS,
                    label = { Text(stringResource(Res.string.series_tab_collections)) },
                    colors = chipColors,
                    border = null,
                )
            }
        }
        HorizontalDivider()
    }
}