// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.foundation.lazy.rememberLazyListState
import snd.komelia.ui.common.components.draggedByMouse
import snd.komelia.settings.model.BadgeKind
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.card_status_new
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.card_status_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.unavailable_title
import snd.komelia.ui.heartbeat.isServerUnreachable
import snd.komelia.ui.heartbeat.guardBookClick

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_pages
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_unavailable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_unavailable_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_more
import androidx.compose.runtime.collectAsState
import snd.komelia.ui.LocalOfflineMode
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.pageReached
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.LocalBookDownloadEvents
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.common.BookReadButton
import snd.komelia.ui.common.components.NoPaddingChip
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.common.menus.BookActionsMenu
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.readIsSupported
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.platform.cursorForHand

@Composable
fun BookImageCard(
    book: KomeliaBook,
    bookMenuActions: BookMenuActions? = null,
    onBookClick: (() -> Unit)? = null,
    onBookReadClick: ((markProgress: Boolean) -> Unit)? = null,
    isSelected: Boolean = false,
    onSelect: (() -> Unit)? = null,
    showSeriesTitle: Boolean = false,
    modifier: Modifier = Modifier,
) {
    InTurn(modifier) {
        BookImageNow(
            book = book,
            bookMenuActions = bookMenuActions,
            onBookClick = onBookClick,
            onBookReadClick = onBookReadClick,
            isSelected = isSelected,
            onSelect = onSelect,
            showSeriesTitle = showSeriesTitle,
            modifier = modifier,
        )
    }
}

@Composable
private fun BookImageNow(
    book: KomeliaBook,
    bookMenuActions: BookMenuActions?,
    onBookClick: (() -> Unit)?,
    onBookReadClick: ((markProgress: Boolean) -> Unit)?,
    isSelected: Boolean,
    onSelect: (() -> Unit)?,
    showSeriesTitle: Boolean,
    modifier: Modifier,
) {
    val libraries = LocalLibraries.current
    val libraryIsDeleted = remember {
        libraries.value.firstOrNull { it.id == book.libraryId }?.unavailable ?: false
    }
    ItemCard(
        modifier = modifier,
        onClick = guardBookClick(book, onBookClick),
        onLongClick = onSelect,
        image = {
            BookHoverOverlay(
                book = book,
                libraryIsDeleted = libraryIsDeleted,
                bookMenuActions = bookMenuActions,
                // a book without a file can't be read offline
                onBookReadClick = if (isUnavailableOffline(book)) null else onBookReadClick,
                onSelect = onSelect,
                isSelected = isSelected,
            ) {
                BookImageOverlay(
                    book = book,
                    libraryIsDeleted = libraryIsDeleted,
                    showSeriesTitle = showSeriesTitle,
                    // the open-book button reads right away (not while selecting, not when it can't be read)
                    onQuickRead = if (onSelect != null && isSelected) null
                    else if (isUnavailableOffline(book)) null
                    else onBookReadClick?.let { { it(true) } },
                ) {
                    BookThumbnail(
                        book.id,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    )
}

@Composable
fun BookSimpleImageCard(
    book: KomeliaBook,
    onBookClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    ItemCard(
        modifier = modifier,
        onClick = guardBookClick(book, onBookClick),
        image = {
            BookImageOverlay(
                book = book,
                libraryIsDeleted = false,
                showTitle = false
            ) {
                BookThumbnail(
                    book.id,
                    drawnTitle = book.metadata.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
    )
}

@Composable
private fun BookImageOverlay(
    book: KomeliaBook,
    libraryIsDeleted: Boolean,
    showTitle: Boolean = true,
    showSeriesTitle: Boolean = false,
    onQuickRead: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val unavailableOffline = isUnavailableOffline(book)
    Box(contentAlignment = Alignment.TopStart) {
        content()
        if (unavailableOffline) {
            // listed so the series is complete offline, but there's no file to read: grey out the cover
            Box(Modifier.matchParentSize().background(Color.DarkGray.copy(alpha = 0.7f)))
        }
        if (showTitle)
            CardGradientOverlay()
        // on this device, and a button to read it now (reading status is spelled out under the title instead)
        val canQuickRead = onQuickRead != null && !book.deleted && !libraryIsDeleted && readIsSupported(book)
        CoverBadges(
            buildMap {
                if (book.downloaded) put(BadgeKind.DOWNLOADED) {
                    DownloadedBadge(outdated = book.isLocalFileOutdated || book.remoteFileUnavailable)
                }
                if (canQuickRead && onQuickRead != null) put(BadgeKind.READ) { QuickReadButton(onQuickRead) }
            }
        )
        Column {
            Spacer(modifier = Modifier.weight(1f))
            Column(Modifier.padding(10.dp)) {
                if (showSeriesTitle && !book.oneshot) {
                    CardOutlinedText(
                        text = book.seriesTitle,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium.copy(color = Color(195, 195, 195)),
                    )
                }
                if (showTitle) {
                    CardOutlinedText(
                        text = book.metadata.title,
                        maxLines = 3
                    )
                }
                // reading status in words: "New" (unread, accent) / "Read" (finished); in progress = the bar below
                val progress = book.readProgress
                if (!unavailableOffline && !(book.deleted || libraryIsDeleted)) when {
                    progress == null -> CardOutlinedText(
                        text = stringResource(Res.string.card_status_new),
                        style = MaterialTheme.typography.labelMedium.copy(color = cardAccent()),
                    )

                    progress.completed -> CardOutlinedText(
                        text = stringResource(Res.string.card_status_read),
                        style = MaterialTheme.typography.labelMedium.copy(color = Color(190, 190, 190)),
                    )

                    else -> {}
                }
                if (book.deleted || libraryIsDeleted) {
                    CardOutlinedText(
                        text = stringResource(Res.string.book_unavailable),
                        textColor = MaterialTheme.colorScheme.error
                    )
                } else if (unavailableOffline) {
                    CardOutlinedText(
                        text = unavailableCaption(),
                        style = MaterialTheme.typography.labelMedium.copy(color = Color(210, 210, 210)),
                    )
                }
            }

            val readProgress = book.readProgress
            if (readProgress != null && !readProgress.completed) {
                // one thin continuous bar (no gap, no stop dot)
                LinearProgressIndicator(
                    progress = { getReadProgressPercentage(book) },
                    color = cardAccent(),
                    trackColor = Color.Black.copy(alpha = 0.6f),
                    gapSize = 0.dp,
                    modifier = Modifier.height(4.dp).fillMaxWidth(),
                    drawStopIndicator = {}
                )
            }
        }
        BookDownloadCardOverlay(book)

    }
}

/**
 * Books without a downloaded file that can't be opened right now: in offline mode (other books of a partly
 * downloaded series), or online while the server isn't answering.
 */
@Composable
fun isUnavailableOffline(book: KomeliaBook): Boolean {
    val isOffline = LocalOfflineMode.current.collectAsState().value
    val serverUnreachable = isServerUnreachable(book.libraryId)
    return (isOffline || serverUnreachable) && !book.downloaded
}

/** Caption for books that can't be opened: "Not available offline" in offline mode, "Not available right now"
 * while online but the server is down. */
@Composable
fun unavailableCaption(): String {
    val isOffline = LocalOfflineMode.current.collectAsState().value
    return stringResource(
        if (isOffline) Res.string.book_unavailable_offline else Res.string.unavailable_title
    )
}

@Composable
private fun BookDownloadCardOverlay(book: KomeliaBook) {
    val downloadEvents = LocalBookDownloadEvents.current
    var downloadEvent: DownloadEvent? by remember { mutableStateOf(null) }
    // by its id: the book is loaded again as others finish, and what is told in that moment must not be missed
    LaunchedEffect(downloadEvents, book.id) {
        downloadEvents?.filter { it.bookId == book.id }?.collect { downloadEvent = it }
    }

    when (val event = downloadEvent) {
        is DownloadEvent.BookDownloadQueued -> {}
        is DownloadEvent.BookDownloadCompleted -> {}
        is DownloadEvent.BookDownloadError -> {}
        is DownloadEvent.BookDownloadProgress -> {

            Box(
                modifier = Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .8f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Download, null, tint = MaterialTheme.colorScheme.tertiary)
                CircularProgressIndicator(
                    progress = { event.completed / event.total.toFloat() },
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                )
            }
        }

        null -> {}
    }

}

@Composable
private fun BookHoverOverlay(
    book: KomeliaBook,
    libraryIsDeleted: Boolean,
    bookMenuActions: BookMenuActions?,
    onBookReadClick: ((Boolean) -> Unit)?,
    isSelected: Boolean,
    onSelect: (() -> Unit)?,
    content: @Composable () -> Unit
) {
    var isActionsMenuExpanded by remember { mutableStateOf(false) }
    var isReadButtonExpanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered = interactionSource.collectIsHoveredAsState()
    val showOverlay = isHovered.value || isActionsMenuExpanded || isReadButtonExpanded || isSelected

    val border =
        if (showOverlay) overlayBorderModifier() else Modifier

    Box(
        modifier = Modifier
            .fillMaxSize()
            .hoverable(interactionSource)
            .then(border),
        contentAlignment = Alignment.Center
    ) {
        content()
        if (showOverlay) {
            val backgroundColor =
                if (isSelected)
                    Modifier.background(MaterialTheme.colorScheme.secondary.copy(alpha = .5f))
                else Modifier
            Column(backgroundColor.fillMaxSize()) {
                if (onSelect != null) {
                    SelectionRadioButton(
                        isSelected,
                        onSelect
                    )
                    Spacer(Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.padding(vertical = 5.dp).fillMaxSize(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val canRead = !book.deleted && readIsSupported(book) && !libraryIsDeleted
                    if (onBookReadClick != null && canRead) {
                        BookReadButton(
                            modifier = Modifier.padding(start = 5.dp, bottom = 5.dp),
                            onRead = { onBookReadClick(true) },
                            onIncognitoRead = { onBookReadClick(false) },
                            onDropdownOpenChange = { isReadButtonExpanded = it }
                        )
                    }

                    Spacer(Modifier.weight(1f))
                    if (bookMenuActions != null)
                        BookMenuActionsDropdown(
                            book = book,
                            bookMenuActions = bookMenuActions,
                            isActionsMenuExpanded = isActionsMenuExpanded,
                            onActionsMenuExpand = { isActionsMenuExpanded = it }
                        )
                }
            }
        }
    }
}

private fun getReadProgressPercentage(book: KomeliaBook): Float {
    val progress = book.readProgress ?: return 0f
    if (progress.completed) return 100f

    val pages = book.media.pagesCount
    return if (pages > 0) (book.pageReached ?: 0) / pages.toFloat() else 0f
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookDetailedListCard(
    book: KomeliaBook,
    onClick: (() -> Unit)? = null,
    bookMenuActions: BookMenuActions? = null,
    onBookReadClick: ((Boolean) -> Unit)? = null,
    isSelected: Boolean = false,
    onSelect: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered = interactionSource.collectIsHoveredAsState()
    Card(
        modifier
            .cursorForHand()
            .combinedClickable(onClick = guardBookClick(book, onClick) ?: {}, onLongClick = onSelect)
            .hoverable(interactionSource)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .heightIn(max = 220.dp)
                .fillMaxWidth()
                .then(
                    if (isSelected) Modifier.background(
                        MaterialTheme.colorScheme.secondary.copy(
                            alpha = .3f
                        )
                    )
                    else Modifier
                )
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                BookSimpleImageCard(book)
                if (onSelect != null && (isSelected || isHovered.value)) {
                    SelectionRadioButton(
                        isSelected,
                        onSelect
                    )
                }
            }
            // like the cover grid: a book without a file can't be read right now (offline or server down)
            val unavailable = isUnavailableOffline(book)
            BookDetailedListDetails(
                book = book,
                bookMenuActions = bookMenuActions,
                onBookReadClick = if (unavailable) null else onBookReadClick,
                unavailable = unavailable,
            )
        }
    }

}

@Composable
private fun BookDetailedListDetails(
    book: KomeliaBook,
    bookMenuActions: BookMenuActions?,
    onBookReadClick: ((Boolean) -> Unit)? = null,
    unavailable: Boolean = false,
) {
    val width = LocalWindowWidth.current
    Column(Modifier.padding(start = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                book.metadata.title,
                fontWeight = FontWeight.Bold,
                maxLines = when (width) {
                    COMPACT, MEDIUM -> 2
                    else -> 4
                }
            )
        }
        if (unavailable) {
            Text(
                unavailableCaption(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val row = rememberLazyListState()
        LazyRow(
            state = row,
            modifier = Modifier.padding(vertical = 5.dp).draggedByMouse(row),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Text(
                    stringResource(Res.string.book_pages, book.media.pagesCount),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            items(book.metadata.tags) {
                NoPaddingChip(
                    borderColor = MaterialTheme.colorScheme.surface,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            book.metadata.summary,
            maxLines = when (width) {
                COMPACT, MEDIUM -> 3
                else -> 4
            },
            style = MaterialTheme.typography.bodyMedium,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 1500.dp)
        )

        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.Start) {
            if (onBookReadClick != null && !book.deleted && readIsSupported(book)) {
                BookReadButton(
                    modifier = Modifier.padding(start = 5.dp, bottom = 5.dp),
                    onRead = { onBookReadClick(true) },
                    onIncognitoRead = { onBookReadClick(false) }
                )
            }
            if (bookMenuActions != null) {
                Box {
                    var isMenuExpanded by remember { mutableStateOf(false) }
                    IconButton(
                        onClick = { isMenuExpanded = true },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Icon(Icons.Default.MoreVert, stringResource(Res.string.button_more))
                    }
                    BookActionsMenu(
                        book = book,
                        actions = bookMenuActions,
                        expanded = isMenuExpanded,
                        showEditOption = true,
                        showDownloadOption = true,
                        onDismissRequest = { isMenuExpanded = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookMenuActionsDropdown(
    book: KomeliaBook,
    bookMenuActions: BookMenuActions,
    isActionsMenuExpanded: Boolean,
    onActionsMenuExpand: (Boolean) -> Unit
) {
    Box {
        IconButton(
            onClick = { onActionsMenuExpand(true) },
            colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Icon(Icons.Default.MoreVert, stringResource(Res.string.button_more))
        }

        BookActionsMenu(
            book = book,
            actions = bookMenuActions,
            expanded = isActionsMenuExpanded,
            showEditOption = true,
            showDownloadOption = true,
            onDismissRequest = { onActionsMenuExpand(false) },
        )
    }
}

