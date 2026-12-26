// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.paged

import androidx.compose.foundation.layout.Box
import snd.komelia.ui.reader.image.common.SwipeTurns
import snd.komelia.ui.reader.image.common.SwipedPages
import snd.komelia.ui.reader.image.common.SwipedView
import androidx.compose.ui.graphics.graphicsLayer
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.ui.reader.image.common.LocalReaderKeys
import snd.komelia.ui.reader.image.common.BookCards
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES_NO_COVER
import snd.komelia.settings.model.PageDisplayLayout.SINGLE_PAGE
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.PagedReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.PagedReadingDirection.RIGHT_TO_LEFT
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.common.PageTurnSteps
import snd.komelia.ui.reader.image.common.PagedReaderHelpDialog
import snd.komelia.ui.reader.image.common.ReaderControlsOverlay
import snd.komelia.ui.reader.image.common.ReaderImageContent
import snd.komelia.ui.reader.image.common.ScalableContainer
import snd.komelia.ui.reader.image.common.LocalReaderPageRetry
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderState.Page
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage

@Composable
fun BoxScope.PagedReaderContent(
    showHelpDialog: Boolean,
    onShowHelpDialogChange: (Boolean) -> Unit,
    showSettingsMenu: Boolean,
    onShowSettingsMenuChange: (Boolean) -> Unit,
    screenScaleState: ScreenScaleState,
    pagedReaderState: PagedReaderState,
    volumeKeysNavigation: Boolean,
    turns: PageTurnSteps? = null,
) {
    val keys = LocalReaderKeys.current
    if (showHelpDialog) {
        PagedReaderHelpDialog(onDismissRequest = { onShowHelpDialogChange(false) })
    }

    val readingDirection = pagedReaderState.readingDirection.collectAsState().value
    val layoutDirection = when (readingDirection) {
        LEFT_TO_RIGHT -> LayoutDirection.Ltr
        RIGHT_TO_LEFT -> LayoutDirection.Rtl
    }
    val spread = pagedReaderState.currentSpread.collectAsState().value
    val pages = spread.pages
    val transitionPage = pagedReaderState.transitionPage.collectAsState().value
    val layoutOffset = pagedReaderState.layoutOffset.collectAsState().value

    val currentContainerSize = screenScaleState.areaSize.collectAsState().value

    // fork (23 Dec): the page a swipe pulls in, or the one it takes out
    val picture: (PagedReaderState.InView) -> SwipedView = {
        SwipedView(if (it.card == null) it.width else currentContainerSize.width.toFloat(), it.staying) {
            Box(
                Modifier.graphicsLayer {
                    scaleX = it.at.scale
                    scaleY = it.at.scale
                    translationX = it.at.offset.x
                    translationY = it.at.offset.y
                }
            ) {
                PagesOrCard(
                    it.spread, it.card, readingDirection, pagedReaderState::wayInto, onOpenOther = {},
                )
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    ReaderControlsOverlay(
        readingDirection = layoutDirection,
        onNexPageClick = pagedReaderState::nextPage,
        onPrevPageClick = pagedReaderState::previousPage,
        contentAreaSize = currentContainerSize,
        swipeTurns = SwipeTurns(
            inView = transitionPage ?: pages.map { it.metadata },
            scale = screenScaleState,
            canTurn = pagedReaderState::canTurn,
            pages = SwipedPages(
                here = { picture(pagedReaderState.inView()) },
                beside = { forward -> pagedReaderState.beside(forward)?.let(picture) },
            ),
            onTurn = { forward -> if (forward) pagedReaderState.nextPage() else pagedReaderState.previousPage() },
        ),
        movesUpwards = { screenScaleState.canPanVertically(fingerMovesUp = true) },
        turns = turns,
        isSettingsMenuOpen = showSettingsMenu,
        onSettingsMenuToggle = { onShowSettingsMenuChange(!showSettingsMenu) },
        modifier = Modifier.onKeyEvent { event ->
            pagedReaderOnKeyEvents(
                event = event,
                key = keys.keyOf(event),
                readingDirection = readingDirection,
                layoutOffset = layoutOffset,
                onReadingDirectionChange = pagedReaderState::onReadingDirectionChange,
                onScaleTypeCycle = pagedReaderState::onScaleTypeCycle,
                onLayoutCycle = pagedReaderState::onLayoutCycle,
                onChangeLayoutOffset = pagedReaderState::onLayoutOffsetChange,
                onPageChange = pagedReaderState::onPageChange,
                onMoveToLastPage = pagedReaderState::moveToLastPage,
                onMoveToNextPage = { coroutineScope.launch { pagedReaderState.nextPage() } },
                onMoveToPrevPage = { coroutineScope.launch { pagedReaderState.previousPage() } },
                volumeKeysNavigation = volumeKeysNavigation
            )
        }
    ) {
        ScalableContainer(scaleState = screenScaleState) {
            // fork: Try again on a failed page
            CompositionLocalProvider(LocalReaderPageRetry provides pagedReaderState::retryCurrentSpread) {
                PagesOrCard(
                    spread, transitionPage, readingDirection,
                    wayInto = pagedReaderState::wayInto,
                    onOpenOther = pagedReaderState::openOtherBook,
                )
            }
        }
    }
}

@Composable
private fun PagesOrCard(
    spread: PagedReaderState.PageSpread,
    card: TransitionPage?,
    readingDirection: PagedReadingDirection,
    wayInto: (KomeliaBook) -> ReaderState.WayIn,
    onOpenOther: (page: Int) -> Unit,
) {
    if (card != null) BookCards(card, wayInto, onOpenOther)
    else when (spread.layout) {
        SINGLE_PAGE -> spread.pages.firstOrNull()?.let { SinglePageLayout(it) }
        DOUBLE_PAGES, DOUBLE_PAGES_NO_COVER -> DoublePageLayout(spread.pages, spread.layout, readingDirection)
    }
}


@Composable
private fun SinglePageLayout(page: Page) {
    Layout(content = { ReaderImageContent(page.imageResult) }) { measurable, constraints ->
        val placeable = measurable.first().measure(constraints)
        val startPadding = (constraints.maxWidth - placeable.width) / 2
        val topPadding = ((constraints.maxHeight - placeable.height) / 2).coerceAtLeast(0)
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeRelative(startPadding, topPadding)
        }
    }
}

@Composable
private fun DoublePageLayout(
    pages: List<Page>,
    layout: PageDisplayLayout,
    readingDirection: PagedReadingDirection,
) {
    Layout(content = {
        when (pages.size) {
            0 -> {}
            1 -> ReaderImageContent(pages.first().imageResult)
            2 -> {
                ReaderImageContent(pages[0].imageResult)
                ReaderImageContent(pages[1].imageResult)
            }

            else -> error("can't display more than 2 images")
        }
    }) { measurables, constraints ->
        val measured = measurables
            .map { it.measure(constraints.copy(maxWidth = constraints.maxWidth / measurables.size)) }
            .let {
                when (readingDirection) {
                    LEFT_TO_RIGHT -> it
                    RIGHT_TO_LEFT -> it.reversed()
                }
            }
        val totalWidth = measured.fold(0) { acc, placeable -> acc + placeable.width }
        var startPadding = (constraints.maxWidth - totalWidth) / 2
        if (pages.size == 1) { // alone, it leaves the other side empty
            val side = sideOf(0, pages.map { it.metadata }, layout, readingDirection)
            startPadding += side * totalWidth / 2
        }

        var widthTaken = startPadding
        layout(constraints.maxWidth, constraints.maxHeight) {
            measured.forEach {
                val topPadding = ((constraints.maxHeight - it.height) / 2).coerceAtLeast(0)
                it.placeRelative(widthTaken, topPadding)
                widthTaken += it.width
            }
        }
    }
}

private fun pagedReaderOnKeyEvents(
    event: KeyEvent,
    key: Key,
    readingDirection: PagedReadingDirection,
    layoutOffset: Boolean,
    onReadingDirectionChange: (PagedReadingDirection) -> Unit,
    onScaleTypeCycle: () -> Unit,
    onLayoutCycle: () -> Unit,
    onChangeLayoutOffset: (Boolean) -> Unit,
    onPageChange: (Int) -> Unit,
    onMoveToLastPage: () -> Unit,
    onMoveToNextPage: () -> Unit,
    onMoveToPrevPage: () -> Unit,
    volumeKeysNavigation: Boolean,
): Boolean {
    if (event.type != KeyUp) {
        return volumeKeysNavigation && (event.key == Key.VolumeUp || event.key == Key.VolumeDown)
    }

    val previousPage = {
        if (readingDirection == LEFT_TO_RIGHT) onMoveToPrevPage()
        else onMoveToNextPage()
    }
    val nextPage = {
        if (readingDirection == LEFT_TO_RIGHT) onMoveToNextPage()
        else onMoveToPrevPage()
    }

    var consumed = true
    when (key) {
        Key.DirectionLeft -> {
            previousPage()
            if (event.isAltPressed) consumed = false
        }

        Key.DirectionRight -> nextPage()
        Key.MoveHome -> onPageChange(0)
        Key.MoveEnd -> onMoveToLastPage()
        Key.L -> onReadingDirectionChange(LEFT_TO_RIGHT)
        Key.R -> onReadingDirectionChange(RIGHT_TO_LEFT)
        Key.C -> if (event.isAltPressed) consumed = false else onScaleTypeCycle()
        Key.D -> onLayoutCycle()
        Key.O -> onChangeLayoutOffset(!layoutOffset)
        Key.VolumeUp -> if (volumeKeysNavigation) previousPage() else consumed = false
        Key.VolumeDown -> if (volumeKeysNavigation) nextPage() else consumed = false
        else -> consumed = false
    }
    return consumed
}
