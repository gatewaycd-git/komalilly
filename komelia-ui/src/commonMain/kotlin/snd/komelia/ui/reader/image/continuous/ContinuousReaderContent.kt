// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import snd.komelia.ui.reader.image.common.LocalReaderKeys
import snd.komelia.ui.reader.image.common.LocalReaderPageRetry
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.reader.image.common.BookCards
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage
import kotlinx.coroutines.flow.Flow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.max
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection.Ltr
import androidx.compose.ui.unit.LayoutDirection.Rtl
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import snd.komelia.image.ReaderImageResult
import snd.komelia.settings.model.ContinuousReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.ContinuousReadingDirection.RIGHT_TO_LEFT
import snd.komelia.settings.model.ContinuousReadingDirection.TOP_TO_BOTTOM
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.common.ContinuousReaderHelpDialog
import snd.komelia.ui.reader.image.common.PageTurnSteps
import snd.komelia.ui.reader.image.common.ReaderControlsOverlay
import snd.komelia.ui.reader.image.common.ReaderImageContent
import snd.komelia.ui.reader.image.common.ScalableContainer
import snd.komelia.ui.reader.image.continuous.ContinuousReaderState.BookPagesInterval

@Composable
fun BoxScope.ContinuousReaderContent(
    showHelpDialog: Boolean,
    onShowHelpDialogChange: (Boolean) -> Unit,
    showSettingsMenu: Boolean,
    onShowSettingsMenuChange: (Boolean) -> Unit,
    screenScaleState: ScreenScaleState,
    continuousReaderState: ContinuousReaderState,
    volumeKeysNavigation: Boolean,
    turns: PageTurnSteps? = null,
) {
    val keys = LocalReaderKeys.current
    val coroutineScope = rememberCoroutineScope()
    val readingDirection = continuousReaderState.readingDirection.collectAsState().value

    val layoutDirection = remember(readingDirection) {
        when (readingDirection) {
            TOP_TO_BOTTOM -> Ltr
            LEFT_TO_RIGHT -> Ltr
            RIGHT_TO_LEFT -> Rtl
        }
    }

    if (showHelpDialog) {
        ContinuousReaderHelpDialog(
            readingDirection = readingDirection,
            onDismissRequest = { onShowHelpDialogChange(false) }
        )
    }

    val areaSize = screenScaleState.areaSize.collectAsState().value
    val keysState = remember(readingDirection, volumeKeysNavigation) {
        KeyMapState(
            readingDirection = readingDirection,
            volumeKeysNavigation = volumeKeysNavigation,
            scrollBy = continuousReaderState::scrollBy,
            scrollForward = { coroutineScope.launch { continuousReaderState.scrollScreenForward() } },
            scrollBackward = { coroutineScope.launch { continuousReaderState.scrollScreenBackward() } },
            scrollToFirstPage = { coroutineScope.launch { continuousReaderState.scrollToBookPage(1) } },
            scrollToLastPage = { coroutineScope.launch { continuousReaderState.scrollToLastPage() } },
            changeReadingDirection = continuousReaderState::onReadingDirectionChange
        )
    }
    ReaderControlsOverlay(
        readingDirection = layoutDirection,
        onNexPageClick = { coroutineScope.launch { continuousReaderState.scrollScreenForward() } },
        onPrevPageClick = { coroutineScope.launch { continuousReaderState.scrollScreenBackward() } },
        contentAreaSize = areaSize,
        isSettingsMenuOpen = showSettingsMenu,
        onSettingsMenuToggle = { onShowSettingsMenuChange(!showSettingsMenu) },
        // read from top to bottom, going up with the finger is reading on
        movesUpwards = { readingDirection == TOP_TO_BOTTOM || screenScaleState.canPanVertically(fingerMovesUp = true) },
        turns = turns,
        modifier = Modifier.onKeyEvent { event ->
            var consumed = true

            when (event.type) {
                KeyDown -> {
                    consumed = when (keys.keyOf(event)) {
                        Key.DirectionLeft -> keysState.onLeftKeyDown()
                        Key.DirectionRight -> keysState.onRightKeyDown()
                        Key.DirectionDown -> keysState.onDownKeyDown()
                        Key.DirectionUp -> keysState.onUpKeyDown()
                        Key.VolumeUp -> keysState.onVolumeUpKeyDown()
                        Key.VolumeDown -> keysState.onVolumeDownKeyDown()
                        else -> false
                    }
                }

                KeyUp -> {
                    consumed = when (keys.keyOf(event)) {
                        Key.MoveHome -> keysState.onScrollToFirstPage()
                        Key.MoveEnd -> keysState.onScrollToLastPage()
                        Key.V -> keysState.onReadingDirectionChange(TOP_TO_BOTTOM)
                        Key.L -> keysState.onReadingDirectionChange(LEFT_TO_RIGHT)
                        Key.R -> keysState.onReadingDirectionChange(RIGHT_TO_LEFT)
                        Key.DirectionDown -> keysState.onDownKeyUp()
                        Key.DirectionUp -> keysState.onUpKeyUp()
                        Key.DirectionRight -> keysState.onRightKeyUp()
                        Key.DirectionLeft -> keysState.onLeftKeyUp(event.isAltPressed)
                        Key.VolumeUp -> keysState.onVolumeUpKeyUp()
                        Key.VolumeDown -> keysState.onVolumeDownKeyUp()
                        else -> false
                    }
                }
            }

            consumed
        }
    ) {
        ScalableContainer(continuousReaderState.screenScaleState) {
            ReaderPages(state = continuousReaderState)
        }
    }
}

@Composable
private fun ReaderPages(state: ContinuousReaderState) {
    val pageIntervals = state.pageIntervals.collectAsState().value
    if (pageIntervals.isEmpty()) return
    val sidePadding = with(LocalDensity.current) { state.sidePaddingPx.collectAsState().value.toDp() }
    val readingDirection = state.readingDirection.collectAsState().value
    when (readingDirection) {
        TOP_TO_BOTTOM -> VerticalLayout(
            state = state,
            pageIntervals = pageIntervals,
            sidePadding = sidePadding
        )

        LEFT_TO_RIGHT -> HorizontalLayout(
            state = state,
            pageIntervals = pageIntervals,
            sidePadding = sidePadding,
            reversed = false
        )

        RIGHT_TO_LEFT -> HorizontalLayout(
            state = state,
            pageIntervals = pageIntervals,
            sidePadding = sidePadding,
            reversed = true
        )
    }
}

@Composable
private fun VerticalLayout(
    state: ContinuousReaderState,
    pageIntervals: List<BookPagesInterval>,
    sidePadding: Dp
) {
    LazyColumn(
        state = state.lazyListState,
        contentPadding = PaddingValues(start = sidePadding, end = sidePadding),
        userScrollEnabled = false,
    ) {
        continuousPagesLayout(state, pageIntervals) { page ->
            var displaySize by remember { mutableStateOf(state.guessPageDisplaySize(page)) }
            LaunchedEffect(Unit) {
                state.getPageDisplaySize(page).collect { displaySize = it }
            }
            val height = displaySize.height
            Column(
                modifier = Modifier
                    .animateContentSize(spring(stiffness = Spring.StiffnessVeryLow))
                    .fillMaxWidth()
                    .background(LocalTheme.current.colors.readerBackground)
            ) {
                ContinuousReaderImage(
                    state = state,
                    page = page,
                    modifier = Modifier.height(with(LocalDensity.current) { height.toDp() })
                )
                Spacer(Modifier.height(state.pageSpacing.collectAsState().value.dp))
            }
        }

    }

    LaunchedEffect(Unit) { handlePageScrollEvents(state) }
}

@Composable
private fun HorizontalLayout(
    state: ContinuousReaderState,
    pageIntervals: List<BookPagesInterval>,
    sidePadding: Dp,
    reversed: Boolean
) {
    LazyRow(
        state = state.lazyListState,
        contentPadding = PaddingValues(top = sidePadding, bottom = sidePadding),
        userScrollEnabled = false,
        reverseLayout = reversed
    ) {
        continuousPagesLayout(state, pageIntervals) { page ->
            var displaySize by remember { mutableStateOf(state.guessPageDisplaySize(page)) }
            LaunchedEffect(Unit) {
                state.getPageDisplaySize(page).collect { displaySize = it }
            }
            val width = displaySize.width
            Row(
                Modifier
                    .animateContentSize(spring(stiffness = Spring.StiffnessVeryLow))
                    .fillMaxHeight()
                    .background(LocalTheme.current.colors.readerBackground)
            ) {
                ContinuousReaderImage(
                    state = state,
                    page = page,
                    modifier = Modifier.width(with(LocalDensity.current) { width.toDp() })
                )
                Spacer(Modifier.width(state.pageSpacing.collectAsState().value.dp))
            }

        }
    }

    LaunchedEffect(Unit) { handlePageScrollEvents(state) }
}

/** fork (23 Dec): a card before each book and after the last one; a book without pages has only its card. */
private fun LazyListScope.continuousPagesLayout(
    state: ContinuousReaderState,
    books: List<BookPagesInterval>,
    pageContent: @Composable (PageMetadata) -> Unit,
) {
    books.forEachIndexed { index, book ->
        // the key keeps the place in the list when the book before this one is put in front of it
        item(key = "before ${book.book.id.value}") {
            if (index == 0) StartOfSeries(state, book) else CardBetween(state, index, books[index - 1], book)
        }
        items(book.pages, key = { it }) { page -> pageContent(page) }
    }
    item(key = "end") { books.lastOrNull()?.let { EndOfSeries(state, it) } }
}

/**
 * The card between two books: come to from the one before, the next book; come to from the one after, the one before.
 * It stays what it was for as long as it is on screen, also when the first page beside it is.
 */
@Composable
private fun CardBetween(state: ContinuousReaderState, index: Int, before: BookPagesInterval, after: BookPagesInterval) {
    val isNextUp = remember(before.book.id) { state.isAhead(index) }
    val other = if (isNextUp) after else before
    val way = remember(other) { state.wayInto(other) }
    BookCards(
        page = if (isNextUp) TransitionPage.BookEnd(before.book, after.book)
        else TransitionPage.BookStart(after.book, before.book),
        wayInto = { way },
        onOpen = { page -> state.openBook(other.book, page) },
        modifier = Modifier.inWholeWindow(state),
    )
}

@Composable
private fun StartOfSeries(state: ContinuousReaderState, first: BookPagesInterval) =
    EdgeOfSeries(state, first, state.isAtStart, TransitionPage.BookStart(first.book, null))

@Composable
private fun EndOfSeries(state: ContinuousReaderState, last: BookPagesInterval) =
    EdgeOfSeries(state, last, state.isAtEnd, TransitionPage.BookEnd(last.book, null))

/** Before the first book and after the last; while the book beyond is still looked up, it doesn't say there is none. */
@Composable
private fun EdgeOfSeries(
    state: ContinuousReaderState,
    book: BookPagesInterval,
    isKnown: Flow<Boolean>,
    page: TransitionPage,
) {
    when {
        // nothing of it is shown but its card, on the other side
        book.pages.isEmpty() -> Spacer(Modifier.size(1.dp))
        isKnown.collectAsState(true).value ->
            BookCards(page, wayInto = { state.wayInto(book) }, onOpen = {}, modifier = Modifier.inWholeWindow(state))

        else -> Box(Modifier.inWholeWindow(state), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}

/** As wide as the window, over the padding at the pages' sides, or in a row as high; no larger than the window. */
@Composable
private fun Modifier.inWholeWindow(state: ContinuousReaderState): Modifier {
    val window = state.screenScaleState.areaSize.collectAsState().value
    val (width, height) = with(LocalDensity.current) { window.width.toDp() to window.height.toDp() }
    val margin = if (height < 700.dp) 8.dp else 40.dp
    return if (state.readingDirection.collectAsState().value == TOP_TO_BOTTOM)
        requiredWidth(width).heightIn(min = 300.dp, max = max(height, 300.dp)).padding(vertical = margin)
    else requiredHeight(height).widthIn(min = 300.dp, max = max(width, 300.dp))
}

private suspend fun handlePageScrollEvents(state: ContinuousReaderState) {
    // fork: a moment with no page on screen (before the first layout, or only a "previous/current book" or "end of
    // the series" card in a short window) is skipped; .first { } threw there and stopped the reader
    fun pages(layout: LazyListLayoutInfo) = layout.visibleItemsInfo.mapNotNull { it.key as? PageMetadata }
    val startPages = snapshotFlow { pages(state.lazyListState.layoutInfo) }.first { it.isNotEmpty() }
    val pageReached = PageReached(startPages.first(), startPages.last())

    snapshotFlow { state.lazyListState.layoutInfo }.collect { layout ->
        state.onLayout(layout)
        val visiblePages = pages(layout)
        if (visiblePages.isEmpty()) return@collect
        val firstPage = visiblePages.first()
        val lastPage = visiblePages.last()
        // fork (12 Dec): other pages are on screen because a book's file was replaced, or the window has another size,
        // not because of scrolling: the next book can show below a new, shorter last page, and the reader must not go
        // on to it by itself
        if (state.isSettling) pageReached.settle(firstPage, lastPage)
        else pageReached.scrolledTo(firstPage, lastPage)?.let { state.onCurrentPageChange(it) }
    }
}

@Composable
private fun ContinuousReaderImage(
    state: ContinuousReaderState,
    page: PageMetadata,
    modifier: Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var imageResult by remember { mutableStateOf<ReaderImageResult?>(null) }
    DisposableEffect(Unit) {
        coroutineScope.launch {
            val result = state.getImage(page)
            result.image?.let { state.onPageDisplay(page, it) }
            imageResult = result
        }

        onDispose {
            imageResult?.image?.let { state.onPageDispose(page) }
        }
    }
    // fork: Try again on a failed page
    val retry: () -> Unit = {
        coroutineScope.launch {
            imageResult = null
            val result = state.retryImage(page)
            result.image?.let { state.onPageDisplay(page, it) }
            imageResult = result
        }
    }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) { CompositionLocalProvider(LocalReaderPageRetry provides retry) { ReaderImageContent(imageResult) } }
}

