// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.series.view

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import snd.komelia.ui.common.isAdminOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_tab_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_tab_collections
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.series_tab_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_komf_actions
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_more
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.model.BooksLayout
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalKomfIntegration
import snd.komelia.ui.LocalKomfMangaBakaIntegration
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.collection.SeriesCollectionsContent
import snd.komelia.ui.collection.SeriesCollectionsState
import snd.komelia.ui.common.details.DetailsBody
import snd.komelia.ui.common.components.FoldBesideCover
import snd.komelia.ui.common.components.LocalTopBarTitle
import snd.komelia.ui.common.components.PHONE_FOLDED_LINES
import snd.komelia.ui.common.components.foldCover
import snd.komelia.ui.common.components.foldText
import snd.komelia.ui.common.components.lines
import snd.komelia.ui.common.components.pageHeading
import snd.komelia.ui.common.components.phoneHeadingStyle
import snd.komelia.ui.common.components.rememberFoldBesideCover
import snd.komelia.ui.common.components.rememberTopBarTitleState
import snd.komelia.ui.common.components.topBar
import snd.komelia.ui.common.components.topBarTitle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.ui.settings.finddetails.FindDetailsSeriesButton
import snd.komelia.ui.common.details.DetailsSourceTag
import snd.komelia.ui.common.details.seriesDetails
import snd.komelia.ui.common.looks.librarySource
import snd.komelia.ui.common.components.AppFilterChipDefaults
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
    nextReadLoading: Boolean = false,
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

    // fork: phones hide the top bar's title while the big heading is on screen
    val titleState = rememberTopBarTitleState()
    CompositionLocalProvider(LocalTopBarTitle provides titleState) {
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
                                // the same row as the regular series header: Read, Download, Find details
                                SeriesDownloadControls(
                                    series = series,
                                    actions = seriesMenuActions,
                                    downloadedBooksCount = downloadedBooksCount,
                                    unavailable = series.deleted || library.unavailable,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    leading = {
                                        SeriesReadButton(
                                            nextRead = nextRead,
                                            loading = nextReadLoading,
                                            onRefresh = onRefreshNextRead,
                                            onRead = onBookReadClick,
                                            showTitle = false,
                                            stretch = windowWidth == COMPACT,
                                        )
                                    },
                                    trailing = { FindDetailsSeriesButton(series) },
                                    below = { SeriesNextReadTitle(nextRead) },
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
                                nextReadLoading = nextReadLoading,
                                onRefreshNextRead = onRefreshNextRead,
                                onRead = onBookReadClick,
                            )
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        TabRow(
                            currentTab = currentTab,
                            onTabChange = onTabChange,
                            showTabs = !booksData.selectionMode,
                            showCollectionsTab = collectionsState.collections.isNotEmpty(),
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

                        // fork: the details, behind their own tab so the books come first
                        SeriesTab.DETAILS -> item(span = { GridItemSpan(maxLineSpan) }) {
                            val details = seriesDetails(series, series.deleted || library.unavailable, onFilterClick)
                            DetailsBody(details, Modifier.padding(top = 12.dp, bottom = 16.dp))
                        }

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
                if (currentTab != SeriesTab.BOOKS) return@remember 3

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
    // fork: the bud at the right end of the top row (the user, 10 Dec); the menu and edit in the page's upper right
    // corner
    BudTitleRow(
        modifier = Modifier.fillMaxWidth().topBar(LocalTopBarTitle.current).padding(top = TITLE_ROW_PADDING),
        startInset = 10.dp,
        end = {
            SeriesActionMenuButton(series, seriesMenuActions)
            SeriesEditDialogButton(series)
            KomfSeriesActionsButton(series)
        },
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

            SelectionContainer(Modifier.weight(1f, fill = false)) {
                Text(
                    mangaBaka.mainTitle.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                )
            }
        } else {
            SelectionContainer(Modifier.weight(1f, fill = false).topBarTitle()) {
                Text(
                    series.metadata.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                )
            }
        }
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
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(Res.string.button_more))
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
    val isAdmin = isAdminOf(series.libraryId)
    val isOffline = LocalOfflineMode.current.collectAsState().value
    var showEditDialog by remember { mutableStateOf(false) }
    if (canEdit(series.libraryId)) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            state = rememberTooltipState(),
            tooltip = { PlainTooltip { Text(stringResource(Res.string.series_edit)) } }
        ) {
            IconButton(onClick = { showEditDialog = true }) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(Res.string.button_edit))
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
        tooltip = { PlainTooltip { Text("Komf actions") } }
    ) {
        IconButton(onClick = { showDropdown = true }) {
            Icon(AppIcons.Outlined.LinkedServices, contentDescription = stringResource(Res.string.button_komf_actions))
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
                    text = { Text("Reset metadata") },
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
 * fork: the series header, laid out for the screen, then its details (one layout for series, books and one-shots,
 * picked in Settings > Appearance: see common/details). Wide and tablet: the name as a heading beside the cover, with
 * the buttons and description. Phone: a smaller cover beside the name, then the buttons and description full width.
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
    nextReadLoading: Boolean = false,
    onRefreshNextRead: suspend () -> Unit,
    onRead: (KomeliaBook, Boolean) -> Unit,
) {
    val width = LocalWindowWidth.current
    val page = LocalPageLayout.current
    val compact = width == COMPACT
    val wide = page.wide
    val unavailable = series.deleted || library.unavailable
    val source = librarySource(library.id, library.name)

    val cover: @Composable (Dp) -> Unit = { coverWidth ->
        Box(
            Modifier.width(coverWidth).aspectRatio(0.703f)
                .shadow(CoverElevation * 2, CoverShape)
                .clip(CoverShape)
        ) {
            SeriesThumbnail(
                seriesId = series.id,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                drawnTitle = series.metadata.title,
            )
        }
    }
    val title: @Composable () -> Unit = {
        // the name level with the cover's top, where it comes from under it
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                series.metadata.title,
                style = when {
                    compact -> phoneHeadingStyle()
                    wide -> MaterialTheme.typography.displaySmall
                    else -> MaterialTheme.typography.headlineLarge
                },
                maxLines = if (compact) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pageHeading(),
            )
            DetailsSourceTag(source, library.id, { onLibraryClick(library) }, onFilterClick)
        }
    }
    val actions: @Composable () -> Unit = {
        // the main action: read (start / continue / again), then Download and Find details as round icons beside it
        SeriesDownloadControls(
            series = series,
            actions = seriesMenuActions,
            downloadedBooksCount = downloadedBooksCount,
            unavailable = unavailable,
            leading = {
                SeriesReadButton(
                    nextRead = nextRead, loading = nextReadLoading, onRefresh = onRefreshNextRead, onRead = onRead,
                    showTitle = false, stretch = compact,
                )
            },
            trailing = { FindDetailsSeriesButton(series) },
            below = { SeriesNextReadTitle(nextRead) },
        )
    }
    // wide screens: the description folds where the cover ends; phones: after a few lines
    val fold = rememberFoldBesideCover()
    val summary: @Composable () -> Unit = {
        Box(Modifier.widthIn(max = page.readingWidth).then(if (compact) Modifier else Modifier.foldText(fold))) {
            SeriesSummary(
                seriesSummary = series.metadata.summary,
                bookSummary = series.booksMetadata.summary,
                bookSummaryNumber = series.booksMetadata.summaryNumber,
                foldedLines = if (compact) PHONE_FOLDED_LINES else fold.lines(summaryStyle()),
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (compact) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // the cover about a third of the phone's width, so it and the name beside it end together
                BoxWithConstraints {
                    val coverWidth = (maxWidth * 0.3f).coerceIn(96.dp, 124.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        cover(coverWidth)
                        Box(Modifier.weight(1f)) { title() }
                    }
                }
                Column { actions() }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 32.dp else 24.dp)) {
                Box(Modifier.foldCover(fold)) { cover(page.cover) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    title()
                    Column(Modifier.padding(top = 4.dp)) { actions() }
                    Box(Modifier.padding(top = 8.dp)) { summary() }
                }
            }
        }
        if (compact) summary()
    }
}

@Composable
private fun TabRow(
    currentTab: SeriesTab,
    onTabChange: (SeriesTab) -> Unit,
    showTabs: Boolean,
    showCollectionsTab: Boolean,
) {
    val chipColors = AppFilterChipDefaults.filterChipColors()
    Column {
        // fork: Books | Details always (like Browse's Series | Books), Collections when the series is in any
        AnimatedVisibility(showTabs) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(
                    onClick = { onTabChange(SeriesTab.BOOKS) },
                    selected = currentTab == SeriesTab.BOOKS,
                    label = { Text(stringResource(Res.string.series_tab_books)) },
                    colors = chipColors,
                    border = null,
                )
                FilterChip(
                    onClick = { onTabChange(SeriesTab.DETAILS) },
                    selected = currentTab == SeriesTab.DETAILS,
                    label = { Text(stringResource(Res.string.series_tab_details)) },
                    colors = chipColors,
                    border = null,
                )
                if (showCollectionsTab) FilterChip(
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