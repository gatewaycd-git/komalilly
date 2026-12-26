// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home

import snd.komelia.ui.common.components.MouseRow
import androidx.compose.foundation.background
import snd.komelia.ui.common.cards.isUnavailableOffline
import snd.komelia.ui.common.cards.unavailableCaption
import snd.komelia.ui.heartbeat.guardBookClick
import snd.komelia.settings.model.BadgeKind
import snd.komelia.ui.common.cards.CoverBadges
import snd.komelia.ui.theme.coverShape
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.theme.LocalPageLayout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_not_on_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_nothing_on_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_nothing_yet
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_shelf_not_loaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_shelf_not_refreshed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_shelf_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_downloaded_not_started
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_book_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_book_number
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_continue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_continue_reading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_not_started
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_on_device
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_page_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_percent_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_see_all
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_streams
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_up_next
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.common.cards.BookImageCard
import snd.komelia.ui.common.cards.DownloadedBadge
import snd.komelia.ui.common.cards.SeriesImageCard
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.SeriesMenuActions
import snd.komelia.ui.reader.BookSourceIcon

/**
 * Home as shelves: a Continue reading card, then each Home filter as a row you scroll sideways, with See all
 * opening that filter as a full grid.
 */
@Composable
fun HomeShelves(
    hero: HomeHero?,
    filters: List<HomeFilterData>,
    localOnly: Boolean,
    unstartedLocal: List<KomeliaBook>,
    cardWidth: Dp,
    onSeeAll: (Int) -> Unit,
    onSeriesClick: (KomeliaSeries) -> Unit,
    seriesMenuActions: SeriesMenuActions,
    bookMenuActions: BookMenuActions,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
    /** fork: Try again on a shelf that couldn't be loaded */
    onRetry: () -> Unit = {},
    /** fork: done loading (and not refreshing), so empty shelves really are empty */
    loaded: Boolean = false,
) {
    val margin = LocalPageLayout.current.margin
    val listState = rememberLazyListState()
    // fork: the shelves are keyed, so the list keeps its place on the shelf it showed when shelves appear above
    // it. Coming back from the downloads (server back up), the Continue reading card, Keep reading and On deck
    // all appeared above the top of the screen and looked missing. A list at the top stays at the top.
    val firstKey = firstItemKey(hero, unstartedLocal, filters, localOnly)
    val shownFirstKey = remember { ShownKey(firstKey) }
    if (firstKey != shownFirstKey.value) {
        // read without observing (lint can't see that through withoutReadObservation)
        @Suppress("FrequentlyChangingValue")
        val atTop = Snapshot.withoutReadObservation {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
        if (atTop) listState.requestScrollToItem(0)
        shownFirstKey.value = firstKey
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 50.dp)) {
        if (hero != null) {
            item(key = "hero") {
                ContinueReadingCard(
                    hero = hero,
                    localOnly = localOnly,
                    onBookClick = onBookClick,
                    onBookReadClick = onBookReadClick,
                    modifier = Modifier.padding(horizontal = margin).padding(top = 4.dp, bottom = 8.dp),
                )
            }
        }
        if (unstartedLocal.isNotEmpty()) {
            item(key = "unstarted-local") {
                Shelf(stringResource(Res.string.home_downloaded_not_started), onSeeAll = null) {
                    items(unstartedLocal, key = { it.id.value }) { book ->
                        BookImageCard(
                            book = book,
                            onBookClick = { onBookClick(book) },
                            onBookReadClick = { onBookReadClick(book, it) },
                            bookMenuActions = bookMenuActions,
                            showSeriesTitle = true,
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
            }
        }
        val nothingOnDevice = hero == null && unstartedLocal.isEmpty() && filters.all { it.isEmpty() }
        // fork: and with nothing at all to show, a line saying so once Home has loaded (it was blank, 5 Dec)
        // (a shelf that couldn't be loaded says so itself)
        val nothingAtAll = loaded && nothingOnDevice && filters.none { it.failed }
        val sayNothing = if (localOnly) nothingOnDevice else nothingAtAll
        if (sayNothing) {
            item(key = "nothing-local") {
                Text(
                    stringResource(if (localOnly) Res.string.home_nothing_on_device else Res.string.home_nothing_yet),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = margin, vertical = 32.dp),
                )
            }
        }
        for (data in filters) {
            when (data) {
                is BookFilterData -> {
                    // the book on the Continue reading card isn't repeated below it
                    val books = data.books.filter { it.id != hero?.book?.id }
                    if (books.isEmpty() && !data.failed) continue
                    item(key = "shelf-${data.filter.order}") {
                        Shelf(
                            shelfName(data.filter.label),
                            onSeeAll = { onSeeAll(data.filter.order) }.takeIf { books.isNotEmpty() },
                            problem = shelfProblem(data.failed, books.isEmpty()),
                            onRetry = onRetry,
                        ) {
                            items(books, key = { it.id.value }) { book ->
                                BookImageCard(
                                    book = book,
                                    onBookClick = { onBookClick(book) },
                                    onBookReadClick = { onBookReadClick(book, it) },
                                    bookMenuActions = bookMenuActions,
                                    showSeriesTitle = true,
                                    modifier = Modifier.width(cardWidth),
                                )
                            }
                        }
                    }
                }

                is SeriesFilterData -> {
                    if (data.series.isEmpty() && !data.failed) continue
                    item(key = "shelf-${data.filter.order}") {
                        Shelf(
                            shelfName(data.filter.label),
                            onSeeAll = { onSeeAll(data.filter.order) }.takeIf { data.series.isNotEmpty() },
                            problem = shelfProblem(data.failed, data.series.isEmpty()),
                            onRetry = onRetry,
                        ) {
                            items(data.series, key = { it.id.value }) { series ->
                                SeriesImageCard(
                                    series = series,
                                    onSeriesClick = { onSeriesClick(series) },
                                    seriesMenuActions = seriesMenuActions,
                                    modifier = Modifier.width(cardWidth),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The first shelf a list was showing at its top; a plain holder, as it changes while composing. */
private class ShownKey(var value: String?)

/** The key of the first item [HomeShelves] shows, in the same order it adds them. */
internal fun firstItemKey(
    hero: HomeHero?,
    unstartedLocal: List<KomeliaBook>,
    filters: List<HomeFilterData>,
    localOnly: Boolean,
): String? {
    if (hero != null) return "hero"
    if (unstartedLocal.isNotEmpty()) return "unstarted-local"
    if (localOnly && filters.all { it.isEmpty() }) return "nothing-local"
    val firstShelf = filters.firstOrNull { !it.isEmpty() || it.failed } ?: return null
    return "shelf-${firstShelf.filter.order}"
}

private fun HomeFilterData.isEmpty() = when (this) {
    is BookFilterData -> books.isEmpty()
    is SeriesFilterData -> series.isEmpty()
}

/** fork: what a shelf that failed to load says under its name: nothing to show, or what it showed before. */
@Composable
private fun shelfProblem(failed: Boolean, empty: Boolean): String? = when {
    !failed -> null
    empty -> stringResource(Res.string.home_shelf_not_loaded)
    else -> stringResource(Res.string.home_shelf_not_refreshed)
}

@Composable
private fun Shelf(
    label: String,
    onSeeAll: (() -> Unit)?,
    /** fork: a shelf that couldn't be loaded says so here, beside Try again */
    problem: String? = null,
    onRetry: () -> Unit = {},
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val margin = LocalPageLayout.current.margin
    Column(Modifier.padding(top = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = margin, end = margin - 12.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp)
            )
            if (onSeeAll != null) TextButton(onClick = onSeeAll) {
                Text(stringResource(Res.string.home_see_all) + " ›")
            }
        }
        if (problem != null) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = margin, end = margin - 12.dp),
        ) {
            Text(
                problem,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.home_shelf_try_again)) }
        }
        val row = rememberLazyListState()
        MouseRow(row) {
            LazyRow(
                state = row,
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                contentPadding = PaddingValues(horizontal = margin),
                content = content,
            )
        }
    }
}

@Composable
private fun ContinueReadingCard(
    hero: HomeHero,
    localOnly: Boolean,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val book = hero.book
    Surface(
        shape = cornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            val wide = maxWidth >= 760.dp
            val narrow = maxWidth < 480.dp
            if (narrow) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        HeroCover(book, Modifier.width(92.dp))
                        HeroDetails(book, showButtons = false, onBookClick, onBookReadClick)
                    }
                    Button(
                        onClick = { onBookReadClick(book, true) },
                        enabled = !isUnavailableOffline(book),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text(stringResource(Res.string.home_continue))
                    }
                    if (hero.upNext.isNotEmpty()) UpNextList(hero.upNext, compact = true, localOnly, onBookClick)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        HeroCover(book, Modifier.width(if (wide) 150.dp else 120.dp))
                        Box(Modifier.weight(1f)) { HeroDetails(book, showButtons = true, onBookClick, onBookReadClick) }
                        if (wide && hero.upNext.isNotEmpty()) {
                            VerticalDivider(Modifier.height(210.dp))
                            Box(Modifier.width(300.dp)) {
                                UpNextList(hero.upNext, compact = false, localOnly, onBookClick)
                            }
                        }
                    }
                    // medium widths: up next goes under the card's row
                    if (!wide && hero.upNext.isNotEmpty()) UpNextList(
                        hero.upNext,
                        compact = true,
                        localOnly,
                        onBookClick
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCover(book: KomeliaBook, modifier: Modifier) {
    // a plain cover behind it, for one that can't be loaded now
    val plain = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.aspectRatio(0.703f).clip(coverShape(10.dp)).background(plain)) {
        BookThumbnail(book.id, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        CoverBadges(
            if (book.downloaded) mapOf(BadgeKind.DOWNLOADED to { DownloadedBadge(outdated = false) }) else emptyMap()
        )
    }
}

@Composable
private fun HeroDetails(
    book: KomeliaBook,
    showButtons: Boolean,
    onBookClick: (KomeliaBook) -> Unit,
    onBookReadClick: (KomeliaBook, Boolean) -> Unit,
) {
    val pages = book.media.pagesCount.coerceAtLeast(1)
    val page = (book.readProgress?.page ?: 0).coerceIn(0, pages)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.home_continue_reading).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            book.metadata.title,
            style = if (showButtons) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BookSourceIcon(isLocal = book.downloaded, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when {
                    isUnavailableOffline(book) -> unavailableCaption()
                    book.downloaded -> stringResource(Res.string.home_on_device)
                    else -> stringResource(Res.string.home_streams)
                } + " · " +
                    stringResource(Res.string.home_book_number, book.number, book.seriesTitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            LinearProgressIndicator(progress = { page.toFloat() / pages }, modifier = Modifier.weight(1f))
            Text(
                stringResource(Res.string.home_page_of, page, pages),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showButtons) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                Button(
                    onClick = { onBookReadClick(book, true) },
                    enabled = !isUnavailableOffline(book),
                    modifier = Modifier.height(44.dp),
                ) {
                    Text(stringResource(Res.string.home_continue))
                }
                OutlinedButton(onClick = { onBookClick(book) }, modifier = Modifier.height(44.dp)) {
                    Text(stringResource(Res.string.home_book_details))
                }
            }
        }
    }
}

@Composable
private fun UpNextList(
    books: List<KomeliaBook>,
    compact: Boolean,
    localOnly: Boolean,
    onBookClick: (KomeliaBook) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
        Text(
            stringResource(Res.string.home_up_next).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (next in books) {
            // On this device: books that aren't downloaded stay listed, greyed, so you see what to download
            val unavailable = isUnavailableOffline(next)
            val missing = unavailable || (localOnly && !next.downloaded)
            val open = guardBookClick(next) { onBookClick(next) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().clip(cornerShape(8.dp)).clickable { open?.invoke() }
                    .alpha(if (missing) 0.45f else 1f),
            ) {
                val plain = MaterialTheme.colorScheme.surfaceVariant
                Box(
                    Modifier.width(if (compact) 34.dp else 44.dp).aspectRatio(0.703f)
                        .clip(coverShape(5.dp)).background(plain)
                ) {
                    BookThumbnail(next.id, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        next.metadata.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        BookSourceIcon(
                            isLocal = next.downloaded,
                            size = 14.dp,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            when {
                                unavailable -> unavailableCaption()
                                missing -> stringResource(Res.string.home_not_on_device)
                                next.downloaded -> stringResource(Res.string.home_on_device) + " · " + readState(next)
                                else -> stringResource(Res.string.home_streams) + " · " + readState(next)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun readState(book: KomeliaBook): String {
    val progress = book.readProgress ?: return stringResource(Res.string.home_not_started)
    val pages = book.media.pagesCount.coerceAtLeast(1)
    return stringResource(Res.string.home_percent_read, (progress.page * 100 / pages).coerceIn(0, 100))
}
