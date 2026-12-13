// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.oneshot

import snd.komelia.ui.common.components.TITLE_ROW_PADDING
import snd.komelia.ui.common.components.BudTitleRow
import snd.komelia.ui.common.isAdminOf
import snd.komelia.ui.common.canEdit
import snd.komelia.ui.common.components.ScreenBackButton
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.common.details.DetailsBody
import snd.komelia.ui.settings.finddetails.FindDetailsSeriesButton
import snd.komelia.ui.book.BookMainInfo
import snd.komelia.ui.book.BookPageTop
import snd.komelia.ui.common.components.TopBarTitleState
import snd.komelia.ui.common.components.rememberTopBarTitleState
import snd.komelia.ui.common.components.topBar
import snd.komelia.ui.common.components.topBarTitle
import snd.komelia.ui.theme.LocalPageLayout
import snd.komelia.ui.common.details.bookDetails
import snd.komelia.ui.common.looks.librarySource
import snd.komelia.ui.collection.SeriesCollectionsContent
import snd.komelia.ui.common.menus.BookMenuActions
import snd.komelia.ui.common.menus.OneshotActionsMenu
import snd.komelia.ui.dialogs.oneshot.OneshotEditDialog
import snd.komelia.ui.library.SeriesScreenFilter
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komelia.ui.readlist.BookReadListsContent
import snd.komga.client.collection.KomgaCollection
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.readlist.KomgaReadList
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_edit
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_more
import org.jetbrains.compose.resources.stringResource

@Composable
fun OneshotScreenContent(
    series: KomeliaSeries,
    book: KomeliaBook,
    library: KomgaLibrary,
    onLibraryClick: (KomgaLibrary) -> Unit,
    onBookReadClick: (markReadProgress: Boolean) -> Unit,
    oneshotMenuActions: BookMenuActions,

    collections: Map<KomgaCollection, List<KomeliaSeries>>,
    onCollectionClick: (KomgaCollection) -> Unit,
    onSeriesClick: (KomeliaSeries) -> Unit,

    readLists: Map<KomgaReadList, List<KomeliaBook>>,
    onReadListClick: (KomgaReadList) -> Unit,
    onReadlistBookClick: (KomeliaBook, KomgaReadList) -> Unit,
    onFilterClick: (SeriesScreenFilter) -> Unit,
    onBookDownload: () -> Unit,
    onBookDownloadDelete: () -> Unit,
    cardWidth: Dp
) {
    val scrollState: ScrollState = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize()) {
        // fork: laid out like a book page (the same top part), phones hiding the top bar's title under the heading
        val titleState = rememberTopBarTitleState()
        OneshotToolBar(series = series, book = book, bookMenuActions = oneshotMenuActions, titleState = titleState)

        val contentPadding = Modifier.padding(horizontal = LocalPageLayout.current.margin)

        Box {
            Column(
                modifier = contentPadding
                    .fillMaxWidth()
                    .verticalScroll(state = scrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.Start
            ) {
                // fork: the details in the layout picked in Settings > Appearance, as on series and book pages
                val source = librarySource(library.id, library.name)
                val details = bookDetails(book, series = series, onFilterClick = onFilterClick)
                BookPageTop(
                    book = book,
                    source = source,
                    titleState = titleState,
                    onLibraryPillClick = { onLibraryClick(library) },
                    onFilterClick = onFilterClick,
                    pillsTrailing = null,
                ) {
                    BookMainInfo(
                        book = book,
                        isLocalCopy = null,
                        library = library,
                        onBookReadPress = onBookReadClick,
                        onDownload = onBookDownload,
                        onDownloadDelete = onBookDownloadDelete,
                        findDetails = { FindDetailsSeriesButton(series) },
                    )
                }
                DetailsBody(details)
                BookReadListsContent(
                    readLists = readLists,
                    onReadListClick = onReadListClick,
                    onBookClick = onReadlistBookClick,
                    cardWidth = cardWidth
                )
                SeriesCollectionsContent(
                    collections = collections,
                    onCollectionClick = onCollectionClick,
                    onSeriesClick = onSeriesClick,
                    cardWidth = cardWidth
                )
            }
            VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
fun OneshotToolBar(
    series: KomeliaSeries,
    book: KomeliaBook,
    bookMenuActions: BookMenuActions,
    titleState: TopBarTitleState? = null,
) {
    // fork: the bud at the right end of the top row (the user, 10 Dec); the menu in the page's upper right corner
    BudTitleRow(
        modifier = Modifier.fillMaxWidth().topBar(titleState).padding(top = TITLE_ROW_PADDING),
        startInset = 10.dp,
        end = { ToolbarOneshotActions(series, book, bookMenuActions) },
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
private fun ToolbarOneshotActions(
    series: KomeliaSeries,
    book: KomeliaBook,
    bookMenuActions: BookMenuActions,
) {
    Row {
        Box {
            var expandActions by remember { mutableStateOf(false) }
            IconButton(onClick = { expandActions = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.button_more))
            }
            OneshotActionsMenu(
                series = series,
                book = book,
                actions = bookMenuActions,
                expanded = expandActions,
                onDismissRequest = { expandActions = false }
            )
        }

        val isAdmin = isAdminOf(series.libraryId)
        var showEditDialog by remember { mutableStateOf(false) }
        if (canEdit(series.libraryId)) {
            IconButton(onClick = { showEditDialog = true }) {
                Icon(Icons.Default.Edit, stringResource(Res.string.button_edit))
            }
        }
        if (showEditDialog) {
            OneshotEditDialog(
                seriesId = series.id,
                series = series,
                book = book,
                onDismissRequest = { showEditDialog = false })
        }
    }
}
