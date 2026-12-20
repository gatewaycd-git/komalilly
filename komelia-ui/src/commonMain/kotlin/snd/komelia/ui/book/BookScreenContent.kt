// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.book

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import snd.komelia.ui.common.isAdminOf
import androidx.compose.ui.layout.ContentScale
import snd.komelia.ui.common.isLocalLibrary
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.ui.text.style.TextDecoration
import snd.komelia.ui.common.details.DetailsBody
import snd.komelia.ui.common.components.FoldBesideCover
import snd.komelia.ui.common.components.TopBarTitleState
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
import snd.komelia.ui.settings.finddetails.FindDetailsBookButton
import snd.komelia.ui.common.details.DetailsSourceTag
import snd.komelia.ui.common.details.SeriesBackButton
import snd.komelia.ui.series.view.summaryStyle
import snd.komelia.ui.common.details.bookDetails
import snd.komelia.ui.common.looks.librarySource
import snd.komelia.ui.common.looks.LibrarySource
import snd.komelia.ui.common.canEdit
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import snd.komelia.ui.common.cards.CoverElevation
import snd.komelia.ui.common.cards.CoverShape
import snd.komelia.ui.theme.LocalPageLayout
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.heartbeat.isServerUnreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_large_file_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_folder_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_choose_again
import snd.komelia.ui.common.components.FilledTonalButton
import snd.komelia.ui.common.components.currentBudStatus
import snd.komelia.ui.common.cards.unavailableCaption
import snd.komelia.ui.common.components.ScreenBackButton
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Delete
import snd.komelia.ui.common.components.RoundIconButton
import snd.komelia.ui.common.components.LocalFilesInfoButton
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import snd.komelia.ui.common.components.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_unavailable_offline
import snd.komelia.ui.common.cards.isUnavailableOffline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_delete_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_delete_downloaded_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.book_download_confirm
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_more
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.LocalBookDownloadEvents
import snd.komelia.ui.LocalOfflineAvailable
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.common.BookReadButton
import snd.komelia.ui.common.components.ExpandableText
import snd.komelia.ui.common.images.BookThumbnail
import snd.komelia.ui.common.menus.BookActionsMenu
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.readIsSupported
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.book.edit.BookEditDialog
import snd.komelia.ui.dialogs.permissions.DownloadConfirmationDialog
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM
import snd.komelia.ui.readlist.BookReadListsContent
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.readlist.KomgaReadList

@Composable
fun BookScreenContent(
    library: KomgaLibrary?,
    book: KomeliaBook?,
    isLocalCopy: Boolean?,
    bookMenuActions: BookMenuActions,
    onBookReadPress: (markReadProgress: Boolean) -> Unit,
    onBookDownload: () -> Unit,
    onBookDownloadDelete: () -> Unit,

    readLists: Map<KomgaReadList, List<KomeliaBook>>,
    onReadListClick: (KomgaReadList) -> Unit,
    onReadListBookPress: (KomeliaBook, KomgaReadList) -> Unit,
    onParentSeriesPress: () -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    cardWidth: Dp
) {

    val scrollState: ScrollState = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize()) {
        if (book == null || library == null) return
        // fork: phones hide the top bar's title while the big heading is on screen
        val titleState = rememberTopBarTitleState()
        BookToolBar(book = book, bookMenuActions = bookMenuActions, titleState = titleState)

        // fork: the screen's page margin (16 / 24 / 32dp)
        val page = LocalPageLayout.current
        val compact = LocalWindowWidth.current == COMPACT
        val contentPadding = Modifier.padding(horizontal = page.margin)

        Box {
            Column(
                modifier = contentPadding
                    .fillMaxWidth()
                    .verticalScroll(state = scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // fork: the top of the page (shared with one-shot pages), then the details in the layout picked
                // in Settings > Appearance (see common/details)
                val source = librarySource(library.id, library.name)
                val details = bookDetails(book, series = null, onFilterClick = onFilterClick)
                BookPageTop(
                    book = book,
                    source = source,
                    titleState = titleState,
                    onLibraryPillClick = { onFilterClick(SeriesScreenFilter()) },
                    onFilterClick = onFilterClick,
                    pillsTrailing = { SeriesBackButton(book.seriesTitle, source, onParentSeriesPress) },
                ) {
                    BookMainInfo(
                        book = book,
                        isLocalCopy = isLocalCopy,
                        library = library,
                        onBookReadPress = onBookReadPress,
                        onDownload = onBookDownload,
                        onDownloadDelete = onBookDownloadDelete,
                    )
                }
                DetailsBody(details)
                BookReadListsContent(
                    readLists = readLists,
                    onReadListClick = onReadListClick,
                    onBookClick = onReadListBookPress,
                    cardWidth = cardWidth
                )
            }
            VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
        }
    }
}

/**
 * fork: the top of a book or one-shot page, laid out for the screen like the series page: the name beside the cover
 * (where it comes from under it, then [pillsTrailing]), the [actions] row, and the description (phones: 4 lines and
 * "More…"; wider screens: folded where the cover ends).
 */
@Composable
internal fun BookPageTop(
    book: KomeliaBook,
    source: LibrarySource,
    titleState: TopBarTitleState,
    onLibraryPillClick: () -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    pillsTrailing: (@Composable () -> Unit)?,
    actions: @Composable () -> Unit,
) {
    val page = LocalPageLayout.current
    val compact = LocalWindowWidth.current == COMPACT
    val cover: @Composable (Dp) -> Unit = { coverWidth ->
        Box(
            Modifier.width(coverWidth).aspectRatio(0.703f)
                .shadow(CoverElevation * 2, CoverShape).clip(CoverShape)
        ) {
            BookThumbnail(
                book.id,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                drawnTitle = book.metadata.title,
            )
        }
    }
    val title: @Composable () -> Unit = {
        // the name level with the cover's top, where it comes from under it
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                book.metadata.title,
                style = when {
                    compact -> phoneHeadingStyle()
                    page.wide -> MaterialTheme.typography.displaySmall
                    else -> MaterialTheme.typography.headlineLarge
                },
                maxLines = if (compact) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pageHeading(titleState),
            )
            // where it comes from, then (on a book page) the way back to its series
            DetailsSourceTag(source, book.libraryId, onLibraryPillClick, onFilterClick, pillsTrailing)
        }
    }
    // wide screens: the description folds where the cover ends; phones: after a few lines
    val fold = rememberFoldBesideCover()
    val summary: @Composable () -> Unit = {
        val where = if (compact) Modifier else Modifier.foldText(fold)
        if (book.metadata.summary.isNotBlank()) Box(Modifier.widthIn(max = page.readingWidth).then(where)) {
            ExpandableText(
                text = book.metadata.summary,
                style = summaryStyle(),
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                foldedLines = if (compact) PHONE_FOLDED_LINES else fold.lines(summaryStyle()),
                smallToggle = true,
            )
        }
    }

    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier.padding(top = 4.dp),
            ) {
                // the cover about a third of the phone's width, ending with the name beside it
                BoxWithConstraints(Modifier.weight(1f)) {
                    val coverWidth = (maxWidth * 0.3f).coerceIn(96.dp, 124.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        cover(coverWidth)
                        Box(Modifier.weight(1f)) { title() }
                    }
                }
            }
            actions()
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (page.wide) 32.dp else 24.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            Box(Modifier.foldCover(fold)) { cover(page.cover) }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                title()
                actions()
                summary()
            }
        }
    }
    if (compact) summary()
}

@Composable
fun BookToolBar(book: KomeliaBook, bookMenuActions: BookMenuActions, titleState: TopBarTitleState? = null) {
    // fork: the bud at the right end of the top row (the user, 10 Dec); the menu in the page's upper right corner
    BudTitleRow(
        modifier = Modifier.fillMaxWidth().topBar(titleState).padding(top = TITLE_ROW_PADDING),
        startInset = 10.dp,
        end = { ToolbarBookActions(book, bookMenuActions) },
    ) {
        ScreenBackButton()
        Text(
            book.metadata.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // fork: the title takes the room, so the menu and edit sit in the page's upper right corner
            modifier = Modifier.weight(1f, fill = false).then(titleState?.let { Modifier.topBarTitle(it) } ?: Modifier)
        )
    }
}

@Composable
internal fun ToolbarBookActions(
    book: KomeliaBook,
    bookMenuActions: BookMenuActions,
) {
    Row {
        Box {
            var expandActions by remember { mutableStateOf(false) }
            IconButton(onClick = { expandActions = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.button_more))
            }
            BookActionsMenu(
                book = book,
                actions = bookMenuActions,
                expanded = expandActions,
                showEditOption = false,
                showDownloadOption = false,
                onDismissRequest = { expandActions = false }
            )
        }

        val isAdmin = isAdminOf(book.libraryId)
        val isOffline = LocalOfflineMode.current.collectAsState().value
        var showEditDialog by remember { mutableStateOf(false) }

        if (canEdit(book.libraryId)) {
            IconButton(onClick = { showEditDialog = true }) {
                Icon(Icons.Default.Edit, stringResource(Res.string.button_edit))
            }
        }
        if (showEditDialog) {
            BookEditDialog(book = book, onDismissRequest = { showEditDialog = false })
        }
    }
}

@Composable
internal fun BookMainInfo(
    book: KomeliaBook,
    isLocalCopy: Boolean?,
    library: KomgaLibrary,
    onBookReadPress: (markReadProgress: Boolean) -> Unit,
    onDownload: () -> Unit,
    onDownloadDelete: () -> Unit,
    /** fork: the Find details button at the row's end (a one-shot's is the series' window) */
    findDetails: @Composable () -> Unit = { FindDetailsBookButton(book) },
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // the way back to its series is the round button after the library pill (SeriesBackButton)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val offlineAvailable = LocalOfflineAvailable.current

            // fork: a book Komga marks Unavailable (its file gone) still reads from its downloaded copy
            val readable = !book.deleted || isLocalCopy == true
            if (readable && !library.unavailable) {
                if (isUnavailableOffline(book)) {
                    Text(
                        unavailableCaption(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (readIsSupported(book)) {
                    // phones: Read takes the row's free width, the round buttons at its end
                    val phone = LocalWindowWidth.current == COMPACT
                    BookReadButton(
                        onRead = { onBookReadPress(true) },
                        onIncognitoRead = { onBookReadPress(false) },
                        isLocalCopy = if (offlineAvailable) isLocalCopy else null,
                        modifier = if (phone) Modifier.weight(1f) else Modifier,
                        stretch = phone,
                    )
                }
                // downloading needs the server
                val serverUnreachable = isServerUnreachable(book.libraryId)
                // fork: a local book is its own file: nothing to download or delete
                val local = isLocalLibrary(book.libraryId)
                val needsDownload = !book.downloaded || book.isLocalFileOutdated
                val canDownload = offlineAvailable && !local && !serverUnreachable && !book.deleted
                if (canDownload && needsDownload) {
                    DownloadButton(book, onDownload)
                }
            }
            if (isLocalLibrary(book.libraryId)) {
                // fork (the user, 6 Dec): where Delete would be, why there is none
                LocalFilesInfoButton()
            } else if (offlineAvailable && book.downloaded) {
                DeleteDownloadedButton(book, onDownloadDelete)
            }
            // Find details beside Download, in plain sight (also in the book menu)
            findDetails()
        }
        FolderNoLeaveNotice(book.libraryId.value)
        // large books stream slowly and load the server: suggest downloading first (online, not downloaded)
        val isOffline = LocalOfflineMode.current.collectAsState().value
        val streamed = LocalOfflineAvailable.current && !isOffline && !book.downloaded
        val remoteBook = !book.deleted && !isLocalLibrary(book.libraryId)
        if (streamed && remoteBook && book.sizeBytes >= LARGE_BOOK_BYTES) {
            Text(
                stringResource(Res.string.book_large_file_hint, book.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


/** Streamed books at least this big get a "download it first" hint on their book page. */
private const val LARGE_BOOK_BYTES = 500L * 1024 * 1024

/** fork: deletes the book's downloaded copy after asking, as deleting a downloaded series does; one tap removed it. */
@Composable
fun DeleteDownloadedButton(book: KomeliaBook, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    // fork: a round icon in the Read button's row, like Download and Find details
    RoundIconButton(
        icon = Icons.Default.Delete,
        label = stringResource(Res.string.book_delete_downloaded),
        onClick = { confirmDelete = true },
        tint = MaterialTheme.colorScheme.error,
        border = MaterialTheme.colorScheme.errorContainer,
    )
    if (confirmDelete) ConfirmationDialog(
        body = stringResource(Res.string.book_delete_downloaded_confirm, book.metadata.title),
        buttonConfirm = stringResource(Res.string.book_delete_downloaded),
        buttonConfirmColor = MaterialTheme.colorScheme.errorContainer,
        onDialogConfirm = onDelete,
        onDialogDismiss = { confirmDelete = false },
    )
}

@Composable
fun DownloadButton(
    book: KomeliaBook,
    onDownload: () -> Unit,
) {
    var showDownloadConfirmation by remember { mutableStateOf(false) }
    val downloadEvents = LocalBookDownloadEvents.current
    var downloadEvent: DownloadEvent? by remember { mutableStateOf(null) }
    LaunchedEffect(downloadEvents, book) {
        downloadEvents?.filter { it.bookId == book.id }?.collect { downloadEvent = it }
    }

    // fork: a round icon in the Read button's row; a ring around it while downloading
    val event = downloadEvent
    RoundIconButton(
        icon = Icons.Default.Download,
        label = stringResource(Res.string.book_download),
        onClick = { showDownloadConfirmation = true },
        enabled = event == null,
        content = if (event is DownloadEvent.BookDownloadProgress) {
            {
                CircularProgressIndicator(
                    progress = { event.completed / event.total.toFloat() },
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(30.dp),
                )
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else null,
    )

    if (showDownloadConfirmation) {

        DownloadConfirmationDialog(
            body = stringResource(Res.string.book_download_confirm, book.metadata.title),
            onConfirm = onDownload,
            onDismiss = { showDownloadConfirmation = false }
        )
    }

}

/**
 * fork (19 Dec, item 7 of the integration-test review): the system no longer lets the app read the folder of the
 * book's library (after a restore onto a new phone): said here, beside Read, with the bud card's Choose it again.
 */
@Composable
private fun FolderNoLeaveNotice(libraryId: String) {
    val bud = currentBudStatus() ?: return
    val mark = bud.marks.collectAsState().value.firstOrNull { it.noLeave && libraryId in it.libraryIds } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.book_folder_no_leave),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        if (bud.chooseAgain != null) FilledTonalButton(onClick = { bud.choosingAgain = mark }) {
            Text(stringResource(Res.string.status_folder_choose_again))
        }
    }
}
