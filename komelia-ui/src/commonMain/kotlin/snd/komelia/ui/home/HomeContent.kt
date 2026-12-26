// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.ui.common.components.ChipText
import snd.komelia.ui.library.NoLibrariesContent
import snd.komelia.ui.library.NoLibraries
import snd.komelia.ui.common.components.BudTitleRow
import androidx.compose.material3.FilledTonalIconButton
import snd.komelia.ui.common.cards.coverGridCells
import snd.komelia.ui.theme.LocalPageLayout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_on_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_show_everything
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.runtime.collectAsState
import snd.komelia.ui.LocalDownloadedSeriesCounts
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_refreshing
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_customize
import snd.komelia.ui.common.components.SortFilterButton
import snd.komelia.ui.common.components.AppFilterChipDefaults
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_filter_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_scroll_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_scroll_on
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.library.LibraryPill
import snd.komga.client.library.KomgaLibraryId
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.cards.SeriesImageCard
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.platform.PlatformType

@Composable
fun HomeContent(
    filters: List<HomeFilterData>,
    hero: HomeHero?,
    heroLocal: HomeHero?,
    unstartedLocal: List<KomeliaBook>,
    localOnly: Boolean,
    canShowLocalOnly: Boolean,
    onLocalOnlyChange: (Boolean) -> Unit,
    onEditStart: () -> Unit,
    libraryIds: List<KomgaLibraryId>,
    onLibrarySelect: ((List<KomgaLibraryId>) -> Unit)?,

    activeFilterNumber: Int,
    onFilterChange: (Int) -> Unit,

    cardWidth: Dp,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions,
    bookMenuActions: BookMenuActions,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
    /** fork: Try again on a shelf that couldn't be loaded */
    onRetry: () -> Unit = {},
    /** fork: Home shows what it showed the last time and is asking the server: the small bud breathes by its title */
    refreshing: Boolean = false,
    /** fork: there is no library to show: said in place of the shelves */
    noLibraries: NoLibraries? = null,
) {
    val gridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    // fork: Home is a Continue reading card and shelves; See all shows one filter in full, with a way back.
    // On this device keeps only downloaded books and series with downloads.
    val local = localOnly && canShowLocalOnly
    val downloadedSeries = LocalDownloadedSeriesCounts.current?.collectAsState()?.value.orEmpty()
    val allFilters = filters
    val filters = remember(allFilters, local, downloadedSeries) {
        if (!local) allFilters
        else allFilters.map { data ->
            when (data) {
                is BookFilterData -> data.copy(books = data.books.filter { it.downloaded })
                is SeriesFilterData -> data.copy(series = data.series.filter { (downloadedSeries[it.id] ?: 0) > 0 })
            }
        }
    }
    Column {
        HomeTopBar(
            title = filters.firstOrNull { it.filter.order == activeFilterNumber }?.let { shelfName(it.filter.label) },
            onBack = { onFilterChange(0) },
            onEditStart = onEditStart,
            localOnly = if (canShowLocalOnly) local else null,
            onLocalOnlyChange = onLocalOnlyChange,
            libraryIds = libraryIds,
            onLibrarySelect = onLibrarySelect,
            refreshing = refreshing,
        )
        if (noLibraries != null) {
            NoLibrariesContent(noLibraries)
            return@Column
        }
        if (activeFilterNumber == 0) {
            HomeShelves(
                hero = if (local) heroLocal else hero,
                filters = filters,
                localOnly = local,
                unstartedLocal = if (local) unstartedLocal else emptyList(),
                cardWidth = cardWidth,
                onSeeAll = {
                    onFilterChange(it)
                    coroutineScope.launch { gridState.scrollToItem(0) }
                },
                onSeriesClick = onSeriesClick,
                seriesMenuActions = seriesMenuActions,
                bookMenuActions = bookMenuActions,
                onBookClick = onBookClick,
                onBookReadClick = onBookReadClick,
                onRetry = onRetry,
                loaded = !refreshing,
            )
            return@Column
        }
        DisplayContent(
            filters = filters,
            activeFilterNumber = activeFilterNumber,

            gridState = gridState,
            cardWidth = cardWidth,
            onSeriesClick = onSeriesClick,
            seriesMenuActions = seriesMenuActions,
            bookMenuActions = bookMenuActions,
            onBookClick = onBookClick,
            onBookReadClick = onBookReadClick,
        )
    }
}

@Suppress("unused")
@Composable
private fun Toolbar(
    filters: List<HomeFilterData>,
    currentFilterNumber: Int,
    onFilterChange: (Int) -> Unit,
    onEditStart: () -> Unit
) {
    // fork: the same chips and the same labelled button on the right as Browse
    val chipColors = AppFilterChipDefaults.filterChipColors()
    val nonEmptyFilters = remember(filters) {
        filters.filter {
            when (it) {
                is BookFilterData -> it.books.isNotEmpty()
                is SeriesFilterData -> it.series.isNotEmpty()
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 16.dp)) {
    Box(Modifier.weight(1f)) {
        val lazyRowState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()

        LazyRow(
            state = lazyRowState,
            modifier = Modifier.animateContentSize(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                Spacer(Modifier.width(20.dp))
            }

            if (filters.size > 1) {
                item {
                    FilterChip(
                        onClick = { onFilterChange(0) },
                        selected = currentFilterNumber == 0,
                        label = { Text(stringResource(Res.string.home_filter_all)) },
                        colors = chipColors,
                        border = null,
                    )
                }
            }
            items(nonEmptyFilters) { data ->
                val display = remember(data.filter) {
                    when (data) {
                        is BookFilterData -> data.books.isNotEmpty()
                        is SeriesFilterData -> data.series.isNotEmpty()
                    }
                }
                if (display) {
                    FilterChip(
                        onClick = { onFilterChange(data.filter.order) },
                        selected = currentFilterNumber == data.filter.order || filters.size == 1,
                        label = { Text(shelfName(data.filter.label)) },
                        colors = chipColors,
                        border = null,
                    )
                }
            }
            item {
                Spacer(Modifier.width(8.dp))
            }
        }

        if (LocalPlatform.current != PlatformType.MOBILE) {
            Row {
                if (lazyRowState.canScrollBackward) {
                    IconButton(
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        onClick = { coroutineScope.launch { lazyRowState.animateScrollBy(-200.0f) } },
                    ) {
                        Icon(Icons.Default.ChevronLeft, stringResource(Res.string.button_scroll_back))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (lazyRowState.canScrollForward) {
                    IconButton(
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        onClick = { coroutineScope.launch { lazyRowState.animateScrollBy(200.0f) } },
                    ) {
                        Icon(Icons.Default.ChevronRight, stringResource(Res.string.button_scroll_on))
                    }
                }
            }
        }
    }
        SortFilterButton(
            changed = false,
            onClick = onEditStart,
            label = stringResource(Res.string.home_customize),
        )
    }
}

@Composable
private fun DisplayContent(
    filters: List<HomeFilterData>,
    activeFilterNumber: Int,
    gridState: LazyGridState,
    cardWidth: Dp,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions,
    bookMenuActions: BookMenuActions,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
) {
    LazyVerticalGrid(
        modifier = Modifier.padding(horizontal = LocalPageLayout.current.margin),
        state = gridState,
        columns = coverGridCells(cardWidth),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 50.dp)
    ) {
        for (data in filters) {
            if (activeFilterNumber == 0 || data.filter.order == activeFilterNumber) {
                when (data) {
                    is BookFilterData -> bookFilterEntry(
                        label = data.filter.label,
                        showLabel = activeFilterNumber == 0,
                        books = data.books,
                        bookMenuActions = bookMenuActions,
                        onBookClick = onBookClick,
                        onBookReadClick = onBookReadClick,
                    )

                    is SeriesFilterData -> seriesFilterEntries(
                        label = data.filter.label,
                        showLabel = activeFilterNumber == 0,
                        series = data.series,
                        onSeriesClick = onSeriesClick,
                        seriesMenuActions = seriesMenuActions,
                    )

                }
            }
        }
    }
}

private fun LazyGridScope.bookFilterEntry(
    label: String,
    showLabel: Boolean,
    books: List<KomeliaBook>,
    bookMenuActions: BookMenuActions,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
) {
    if (books.isEmpty()) return

    // the header above already names the shelf
    if (showLabel) item(span = { GridItemSpan(maxLineSpan) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(shelfName(label), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            HorizontalDivider()
        }
    }
    items(books, key = { it.id.value }) { book ->
        BookImageCard(
            book = book,
            onBookClick = { onBookClick(book) },
            onBookReadClick = { onBookReadClick(book, it) },
            bookMenuActions = bookMenuActions,
            showSeriesTitle = true,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun LazyGridScope.seriesFilterEntries(
    label: String,
    showLabel: Boolean,
    series: List<KomeliaSeries>,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions,
) {
    if (series.isEmpty()) return
    if (showLabel) item(span = { GridItemSpan(maxLineSpan) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shelfName(label), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            HorizontalDivider()
        }
    }

    items(series, key = { it.id.value }) {
        SeriesImageCard(
            series = it,
            onSeriesClick = { onSeriesClick(it) },
            seriesMenuActions = seriesMenuActions,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Home's title (or the filter shown in full, with a back arrow), Everything | On this device, the library pill and
 * the Customize button. Phones: title and pill on the first row, the chips and Customize below.
 */
@Composable
private fun HomeTopBar(
    title: String?,
    onBack: () -> Unit,
    onEditStart: () -> Unit,
    localOnly: Boolean?,
    onLocalOnlyChange: (Boolean) -> Unit,
    libraryIds: List<KomgaLibraryId>,
    onLibrarySelect: ((List<KomgaLibraryId>) -> Unit)?,
    refreshing: Boolean = false,
) {
    val page = LocalPageLayout.current
    val windowWidth = LocalWindowWidth.current
    // a shelf opened with See all has a long name: on medium widths (tablet portrait) use the two-row layout too
    val compact = windowWidth == WindowSizeClass.COMPACT || (title != null && windowWidth == WindowSizeClass.MEDIUM)
    // the title gives way (ellipsis) so the chips, pill and Customize keep their size; a long filter name
    // ("Recently read books") used to squeeze Customize into a column one letter wide
    // fork (10 Dec): on a wide screen's one-row header the title is a size up (28 sp), so it holds its own across
    // the width; the row keeps its height, so the bud stays where it is on every screen
    val heading: @Composable RowScope.(style: TextStyle) -> Unit = { style ->
        if (title != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.home_title))
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
        Text(
            title ?: stringResource(Res.string.home_title),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
    // fork: the bud at the right end of the title row, as on every screen (the user, 10 Dec): breathing while
    // Home asks the server for what's there now (shown from what was kept the last time), its ring saying when a
    // server has something going on
    val refreshingDescription = stringResource(Res.string.home_refreshing)
    val chips: @Composable () -> Unit = {
        if (localOnly != null) {
            // Everything | On this device, styled like Browse's Series | Books
            val chipColors = AppFilterChipDefaults.filterChipColors()
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                FilterChip(
                    selected = !localOnly,
                    onClick = { onLocalOnlyChange(false) },
                    label = { ChipText(stringResource(Res.string.home_show_everything)) },
                    colors = chipColors,
                    border = null,
                )
                FilterChip(
                    selected = localOnly,
                    onClick = { onLocalOnlyChange(true) },
                    label = { ChipText(stringResource(Res.string.home_on_device)) },
                    leadingIcon = { Icon(Icons.Filled.TabletAndroid, null, Modifier.size(16.dp)) },
                    colors = chipColors,
                    border = null,
                )
            }
        }
    }
    val pill: @Composable () -> Unit = {
        if (onLibrarySelect != null) LibraryPill(chosen = libraryIds, onSelect = onLibrarySelect)
    }
    val customize: @Composable (Modifier) -> Unit = { modifier ->
        SortFilterButton(
            changed = false,
            onClick = onEditStart,
            label = stringResource(Res.string.home_customize),
            modifier = modifier,
        )
    }
    val customizeIcon: @Composable () -> Unit = {
        FilledTonalIconButton(onClick = onEditStart) {
            Icon(Icons.Default.Tune, stringResource(Res.string.home_customize))
        }
    }
    // the margins are the title row's own (see BudTitleRow), so the bud is as far from the edge as on every screen
    val startInset = page.margin - 12.dp
    val padding = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)
    // fork: what decides is the header's own width: on a 7" tablet (600 dp) or a desktop window with the sidebar
    // open, one row squeezed the title to ".."; under 840 dp the two-row layout is used
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (compact || maxWidth < TWO_ROW_HEADER_BELOW) {
        BudTitleRow(
            modifier = padding,
            startInset = startInset,
            endInset = page.margin,
            refreshing = refreshing,
            refreshingDescription = refreshingDescription,
            end = {
                pill()
                // fork: without the chips (offline, server down) Customize is an icon here; on a row of its own
                // it stood alone under the pill
                if (localOnly == null) {
                    Spacer(Modifier.width(8.dp))
                    customizeIcon()
                }
            },
            // the chips, and Customize as wide as the pill and the bud above it, so the right edges line up
            secondStart = if (localOnly == null) null else {
                {
                    Spacer(Modifier.width(12.dp))
                    chips()
                }
            },
            secondEnd = if (localOnly == null) null else {
                { customize(Modifier.weight(1f)) }
            },
            // where the words are too long for one row: in the same place, never on a row below
            secondEndShort = if (localOnly == null) null else {
                { customizeIcon() }
            },
        ) { heading(MaterialTheme.typography.headlineSmall) }
    } else {
        BudTitleRow(
            modifier = padding,
            startInset = startInset,
            endInset = page.margin,
            refreshing = refreshing,
            refreshingDescription = refreshingDescription,
            end = {
                pill()
                Spacer(Modifier.width(8.dp))
                customize(Modifier)
            },
        ) {
            heading(MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(16.dp))
            chips()
        }
    }
    }
}

/** fork: narrower than this, Home's and Browse's headers put their chips on a second row. */
internal val TWO_ROW_HEADER_BELOW = 840.dp
