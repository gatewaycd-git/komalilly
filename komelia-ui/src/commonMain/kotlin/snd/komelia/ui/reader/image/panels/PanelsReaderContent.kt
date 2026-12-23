// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.panels

import snd.komelia.ui.reader.image.common.SwipeTurns
import snd.komelia.ui.reader.image.common.LocalReaderKeys
import snd.komelia.ui.reader.image.common.NextUpCard
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookEnd
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookStart

@Composable
fun BoxScope.PanelsReaderContent(
    showHelpDialog: Boolean,
    onShowHelpDialogChange: (Boolean) -> Unit,
    showSettingsMenu: Boolean,
    onShowSettingsMenuChange: (Boolean) -> Unit,
    screenScaleState: ScreenScaleState,
    panelsReaderState: PanelsReaderState,
    volumeKeysNavigation: Boolean,
    turns: PageTurnSteps? = null,
) {
    val keys = LocalReaderKeys.current
    if (showHelpDialog) {
        PagedReaderHelpDialog(onDismissRequest = { onShowHelpDialogChange(false) })
    }

    val readingDirection = panelsReaderState.readingDirection.collectAsState().value
    val layoutDirection = when (readingDirection) {
        LEFT_TO_RIGHT -> LayoutDirection.Ltr
        RIGHT_TO_LEFT -> LayoutDirection.Rtl
    }
    val page = panelsReaderState.currentPage.collectAsState().value
    val currentContainerSize = screenScaleState.areaSize.collectAsState().value

    val coroutineScope = rememberCoroutineScope()
    ReaderControlsOverlay(
        readingDirection = layoutDirection,
        onNexPageClick = panelsReaderState::nextPanel,
        onPrevPageClick = panelsReaderState::previousPanel,
        contentAreaSize = currentContainerSize,
        // the panels are on one page, so nothing comes in beside it
        swipeTurns = SwipeTurns(
            inView = listOf(
                panelsReaderState.currentPageIndex.collectAsState().value,
                panelsReaderState.transitionPage.collectAsState().value,
            ),
            scale = screenScaleState,
            canTurn = panelsReaderState::canTurn,
        ),
        turns = turns,
        isSettingsMenuOpen = showSettingsMenu,
        onSettingsMenuToggle = { onShowSettingsMenuChange(!showSettingsMenu) },
        modifier = Modifier.onKeyEvent { event ->
            pagedReaderOnKeyEvents(
                event = event,
                key = keys.keyOf(event),
                readingDirection = readingDirection,
                onReadingDirectionChange = panelsReaderState::onReadingDirectionChange,
                onMoveToNextPage = { coroutineScope.launch { panelsReaderState.nextPanel() } },
                onMoveToPrevPage = { coroutineScope.launch { panelsReaderState.previousPanel() } },
                volumeKeysNavigation = volumeKeysNavigation
            )
        }
    ) {
        ScalableContainer(scaleState = screenScaleState) {
            // fork: Try again on a failed page
            CompositionLocalProvider(LocalReaderPageRetry provides panelsReaderState::retryCurrentPage) {
                val transitionPage = panelsReaderState.transitionPage.collectAsState().value
                if (transitionPage != null) {
                    TransitionPage(transitionPage, onContinue = panelsReaderState::nextPanel)
                } else {
                    page?.let {
                        Box(contentAlignment = Alignment.Center) {
                            ReaderImageContent(page.imageResult)
                        }
    //                    SinglePageLayout(page)
                    }
                }
            }
        }
    }
}


@Composable
private fun TransitionPage(page: TransitionPage, onContinue: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (page) {
            is BookEnd -> NextUpCard(
                finished = page.currentBook,
                next = page.nextBook,
                onContinue = onContinue,
            )

            is BookStart -> {
                if (page.previousBook != null) {
                    Column {
                        Text("Previous:", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            page.previousBook.metadata.title,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                } else {
                    Text("There's no previous book")

                }
                Spacer(Modifier.size(50.dp))
                Column {
                    Text("Current:", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        page.currentBook.metadata.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                }

            }
        }
    }
}

@Composable
private fun SinglePageLayout(page: PanelsReaderState.PanelsPage) {
    Layout(content = { ReaderImageContent(page.imageResult) }) { measurable, constraints ->
        val placeable = measurable.first().measure(constraints)
        val startPadding = (constraints.maxWidth - placeable.width) / 2
        val topPadding = ((constraints.maxHeight - placeable.height) / 2).coerceAtLeast(0)
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeRelative(startPadding, topPadding)
        }
    }
}

private fun pagedReaderOnKeyEvents(
    event: KeyEvent,
    key: Key,
    readingDirection: PagedReadingDirection,
    onReadingDirectionChange: (PagedReadingDirection) -> Unit,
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
        Key.L -> onReadingDirectionChange(LEFT_TO_RIGHT)
        Key.R -> onReadingDirectionChange(RIGHT_TO_LEFT)
        Key.VolumeUp -> if (volumeKeysNavigation) previousPage() else consumed = false
        Key.VolumeDown -> if (volumeKeysNavigation) nextPage() else consumed = false
        else -> consumed = false
    }
    return consumed
}
