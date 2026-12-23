// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerHoverIcon
import kotlin.math.abs
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.ui.LocalTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_type_continuous
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_type_paged
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_type_panels
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.rememberResourceEnvironment
import snd.komelia.AppNotification
import snd.komelia.settings.model.ReaderType.CONTINUOUS
import snd.komelia.settings.model.ReaderType.PAGED
import snd.komelia.settings.model.ReaderType.PANELS
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.backKey
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.continuous.ContinuousReaderContent
import snd.komelia.ui.reader.image.continuous.ContinuousReaderState
import snd.komelia.ui.reader.image.paged.PagedReaderContent
import snd.komelia.ui.reader.image.paged.PagedReaderState
import snd.komelia.ui.reader.image.panels.PanelsReaderContent
import snd.komelia.ui.reader.image.panels.PanelsReaderState
import snd.komelia.ui.reader.image.settings.SettingsOverlay
import snd.komelia.ui.settings.imagereader.onnxruntime.OnnxRuntimeSettingsState
import snd.komelia.ui.strings.AppStrings

@Composable
fun ReaderContent(
    commonReaderState: ReaderState,
    pagedReaderState: PagedReaderState,
    continuousReaderState: ContinuousReaderState,
    panelsReaderState: PanelsReaderState?,
    onnxRuntimeSettingsState: OnnxRuntimeSettingsState?,
    screenScaleState: ScreenScaleState,

    isColorCorrectionActive: Boolean,
    onColorCorrectionClick: () -> Unit,
    onExit: () -> Unit,
    /** fork (23 Dec): the explanation over the first book, on a computer. */
    hint: ReaderHint = remember { ReaderHint() },
) {
    var showHelpDialog by remember { mutableStateOf(false) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    if (LocalPlatform.current == MOBILE) {
        val windowState = LocalWindowState.current
        DisposableEffect(showSettingsMenu) {
            if (showSettingsMenu) {
                windowState.setFullscreen(false)
            } else {
                windowState.setFullscreen(true)
            }
            onDispose {
                windowState.setFullscreen(false)
            }
        }
    }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        screenScaleState.composeScope = coroutineScope
    }
    val density = LocalDensity.current
    LaunchedEffect(density) {
        commonReaderState.pixelDensity.value = density
    }
    ReaderTypeNotification(commonReaderState, pagedReaderState, continuousReaderState, panelsReaderState)

    val topLevelFocus = remember { FocusRequester() }
    val volumeKeysNavigation = commonReaderState.volumeKeysNavigation.collectAsState().value
    val readerGestures = ReaderGestures(
        swipeToTurnPages = commonReaderState.swipeToTurnPages.collectAsState().value,
        controlsByDoubleTap = commonReaderState.controlsByDoubleTap.collectAsState().value,
    )
    var hasFocus by remember { mutableStateOf(false) }
    val keys = LocalReaderKeys.current
    val readerType = commonReaderState.readerType.collectAsState().value
    val way = readingWay(readerType, pagedReaderState, continuousReaderState, panelsReaderState)
    val showsTurns = LocalPlatform.current == DESKTOP

    val onBack = { if (showSettingsMenu) showSettingsMenu = false else onExit() }
    BackPressHandler(onBack)
    Box(
        Modifier
            .fillMaxSize()
            // black behind the pages unless "Reader follows the theme" is on (Settings > Appearance)
            .background(LocalTheme.current.colors.readerBackground)
            .onSizeChanged {
                screenScaleState.setAreaSize(it)
            }
            .backKey(onBack)
            .onPreviewKeyEvent { hint.onKey(it) }
            .focusable()
            .focusRequester(topLevelFocus)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onKeyEvent { event ->
                if (event.type != KeyUp) return@onKeyEvent false

                var consumed = true
                when (keys.keyOf(event)) {
                    Key.M -> showSettingsMenu = !showSettingsMenu
                    Key.Escape -> showSettingsMenu = false
                    Key.H -> showHelpDialog = true
                    Key.DirectionLeft -> if (event.isAltPressed) onExit() else consumed = false
                    Key.U -> commonReaderState.onStretchToFitCycle()
                    Key.C -> if (event.isAltPressed) commonReaderState.onColorCorrectionDisable() else consumed = false
                    else -> consumed = false
                }
                consumed
            }
    ) {
        val areaSize = screenScaleState.areaSize.collectAsState()
        if (areaSize.value == IntSize.Zero) {
            LoadingMaxSizeIndicator()
            return
        }

        // text between the pages ("Finished", "Previous") is on the reader's background, not the theme's
        val textColor = textColorOn(LocalTheme.current.colors.readerBackground)
        CompositionLocalProvider(
            LocalReaderGestures provides readerGestures,
            LocalContentColor provides textColor,
        ) {
        when (readerType) {
            PAGED -> {
                PagedReaderContent(
                    showHelpDialog = showHelpDialog,
                    onShowHelpDialogChange = { showHelpDialog = it },
                    showSettingsMenu = showSettingsMenu,
                    onShowSettingsMenuChange = { showSettingsMenu = it },
                    screenScaleState = screenScaleState,
                    pagedReaderState = pagedReaderState,
                    volumeKeysNavigation = volumeKeysNavigation,
                    turns = if (showsTurns) pagedTurnSteps(commonReaderState, pagedReaderState) else null,
                )
            }

            CONTINUOUS -> {
                ContinuousReaderContent(
                    showHelpDialog = showHelpDialog,
                    onShowHelpDialogChange = { showHelpDialog = it },
                    showSettingsMenu = showSettingsMenu,
                    onShowSettingsMenuChange = { showSettingsMenu = it },
                    screenScaleState = screenScaleState,
                    continuousReaderState = continuousReaderState,
                    volumeKeysNavigation = volumeKeysNavigation,
                    turns = if (showsTurns) continuousTurnSteps(continuousReaderState, way.words) else null,
                )
            }

            PANELS -> {
                check(panelsReaderState != null)
                PanelsReaderContent(
                    showHelpDialog = showHelpDialog,
                    onShowHelpDialogChange = { showHelpDialog = it },
                    showSettingsMenu = showSettingsMenu,
                    onShowSettingsMenuChange = { showSettingsMenu = it },
                    screenScaleState = screenScaleState,
                    panelsReaderState = panelsReaderState,
                    volumeKeysNavigation = volumeKeysNavigation,
                    turns = if (showsTurns) panelTurnSteps(commonReaderState, panelsReaderState) else null,
                )
            }

        }
        }

        SettingsOverlay(
            show = showSettingsMenu,
            commonReaderState = commonReaderState,
            pagedReaderState = pagedReaderState,
            continuousReaderState = continuousReaderState,
            panelsReaderState = panelsReaderState,
            onnxRuntimeSettingsState = onnxRuntimeSettingsState,
            screenScaleState = screenScaleState,
            isColorCorrectionsActive = isColorCorrectionActive,
            onColorCorrectionClick = onColorCorrectionClick,
            onBackPress = onExit,
            ohShowHelpDialogChange = { showHelpDialog = it },
        )

        EInkFlashOverlay(
            enabled = commonReaderState.flashOnPageChange.collectAsState().value,
            pageChangeFlow = commonReaderState.pageChangeFlow,
            flashEveryNPages = commonReaderState.flashEveryNPages.collectAsState().value,
            flashWith = commonReaderState.flashWith.collectAsState().value,
            flashDuration = commonReaderState.flashDuration.collectAsState().value
        )
        CompositionLocalProvider(LocalReaderGestures provides readerGestures) { ReaderHintOverlay(hint, way) }
    }
    LaunchedEffect(hasFocus) {
        if (!hasFocus) topLevelFocus.requestFocus()
    }
}

@Composable
fun ReaderControlsOverlay(
    readingDirection: LayoutDirection,
    onNexPageClick: suspend () -> Unit,
    onPrevPageClick: suspend () -> Unit,
    isSettingsMenuOpen: Boolean,
    onSettingsMenuToggle: () -> Unit,
    contentAreaSize: IntSize,
    modifier: Modifier,
    /**
     * Paged and panel modes: whether a sideways drag would still pan the page (finger moving left or right); a
     * swipe turns the page only when it wouldn't. Null: no sideways swipes (continuous mode scrolls instead).
     */
    swipePaging: ((fingerMovesLeft: Boolean) -> Boolean)? = null,
    /** fork (23 Dec): what the sides do now, shown while the mouse moves over the page. Null: not shown (no mouse). */
    turns: PageTurnSteps? = null,
    content: @Composable () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val gestures = LocalReaderGestures.current
    val mouse = remember { PageMouse(coroutineScope) }
    val leftAction = {
        if (isSettingsMenuOpen) onSettingsMenuToggle()
        else if (readingDirection == LayoutDirection.Ltr) coroutineScope.launch { onPrevPageClick() }
        else coroutineScope.launch { onNexPageClick() }
    }
    // with "controls by double tap" a tap in the middle does nothing; double tap / swipe up opens them
    val centerAction = { if (!gestures.controlsByDoubleTap || isSettingsMenuOpen) onSettingsMenuToggle() }
    val rightAction = {
        if (isSettingsMenuOpen) onSettingsMenuToggle()
        else if (readingDirection == LayoutDirection.Ltr) coroutineScope.launch { onNexPageClick() }
        else coroutineScope.launch { onPrevPageClick() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusable()
            .pointerInput(
                contentAreaSize,
                readingDirection,
                onSettingsMenuToggle,
                isSettingsMenuOpen
            ) {
                val onTap = { offset: Offset ->
                    when (PagePart.at(offset.x, contentAreaSize.width)) {
                        PagePart.LEFT -> leftAction()
                        PagePart.MIDDLE -> centerAction()
                        PagePart.RIGHT -> rightAction()
                    }
                }
                if (gestures.controlsByDoubleTap) {
                    detectTapGestures(onTap = { onTap(it) }, onDoubleTap = { onSettingsMenuToggle() })
                } else detectTapGestures { onTap(it) }
            }
            .then(
                if (swipePaging == null && !gestures.controlsByDoubleTap) Modifier
                else Modifier.readerSwipes(
                    areaSize = contentAreaSize,
                    onSwipe = { fingerMovesLeft ->
                        if (!isSettingsMenuOpen) {
                            val forward = (readingDirection == LayoutDirection.Ltr) == fingerMovesLeft
                            coroutineScope.launch { if (forward) onNexPageClick() else onPrevPageClick() }
                        }
                    },
                    canSwipeSideways = { fingerMovesLeft ->
                        swipePaging != null && gestures.swipeToTurnPages && !swipePaging(fingerMovesLeft)
                    },
                    onSwipeUp = { if (gestures.controlsByDoubleTap && !isSettingsMenuOpen) onSettingsMenuToggle() },
                )
            )
            .then(if (turns == null) Modifier else Modifier.watchedBy(mouse))
            .pointerHoverIcon(
                if (turnsPage(turns, mouse.part, readingDirection)) PointerIcon.Hand else PointerIcon.Default
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
        // with the controls open, a click anywhere closes them
        if (turns != null && !isSettingsMenuOpen) PageTurnSigns(turns, mouse, readingDirection)
    }
}

internal fun textColorOn(background: Color): Color =
    if (background.luminance() > 0.5f) Color.Black else Color.White

@Composable
private fun ReaderTypeNotification(
    commonReaderState: ReaderState,
    pagedReaderState: PagedReaderState,
    continuousReaderState: ContinuousReaderState,
    panelsReaderState: PanelsReaderState?,
) {
    val notifications = LocalNotifications.current
    val environment = rememberResourceEnvironment()

    LaunchedEffect(Unit) {
        // fork (20 Dec): this runs again whenever the screen is made anew (the device turned); once per reader opening
        if (commonReaderState.readerTypeTold) return@LaunchedEffect
        commonReaderState.readerTypeTold = true
        val str = when (commonReaderState.readerType.value) {
            PAGED -> buildString {
                append(getString(environment, Res.string.reader_type_paged))
                append("\n")
                append(
                    getString(
                        environment,
                        AppStrings.forReadingDirection(pagedReaderState.readingDirection.value)
                    )
                )
            }

            PANELS -> buildString {
                append(getString(environment, Res.string.reader_type_panels))
                append("\n")
                append(
                    getString(
                        environment,
                        AppStrings.forReadingDirection(panelsReaderState!!.readingDirection.value)
                    )
                )
            }

            CONTINUOUS -> buildString {
                append(getString(environment, Res.string.reader_type_continuous))
                append("\n")
                append(
                    getString(
                        environment,
                        AppStrings.forReadingDirection(continuousReaderState.readingDirection.value)
                    )
                )
            }
        }

        notifications.add(AppNotification.Normal(str))
    }
}


/** Settings > Reading > "Swipe to turn pages" and "Reader controls by double tap or swipe up". */
data class ReaderGestures(val swipeToTurnPages: Boolean = true, val controlsByDoubleTap: Boolean = false)

val LocalReaderGestures = staticCompositionLocalOf { ReaderGestures() }

/**
 * Watches whole swipes without consuming them (the page's own pan and zoom still get every event): a quick
 * sideways swipe of at least an eighth of the width calls [onSwipe] when [canSwipeSideways] allows it (checked at
 * the start, so a zoomed page pans first); a long swipe up (a quarter of the height) calls [onSwipeUp].
 * One finger only; a pinch never counts.
 */
private fun Modifier.readerSwipes(
    areaSize: IntSize,
    onSwipe: (fingerMovesLeft: Boolean) -> Unit,
    canSwipeSideways: (fingerMovesLeft: Boolean) -> Boolean,
    onSwipeUp: () -> Unit,
): Modifier = pointerInput(areaSize) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        // decided at the start: could the page pan each way, or is it at its edge
        val allowLeft = canSwipeSideways(true)
        val allowRight = canSwipeSideways(false)
        val swipe = awaitSwipeEnd(down) ?: return@awaitEachGesture
        val dx = swipe.x
        val dy = swipe.y
        val sideways = abs(dx) > areaSize.width / 8f && abs(dx) > abs(dy) * 1.5f && swipe.quick
        val up = -dy > areaSize.height / 4f && abs(dy) > abs(dx) * 1.5f
        when {
            sideways && dx < 0 && allowLeft -> onSwipe(true)
            sideways && dx > 0 && allowRight -> onSwipe(false)
            up -> onSwipeUp()
        }
    }
}

private class SwipeEnd(val x: Float, val y: Float, val quick: Boolean)

/** Follows the first finger until it lifts; null when a second finger joined (a pinch is never a swipe). */
private suspend fun AwaitPointerEventScope.awaitSwipeEnd(down: PointerInputChange): SwipeEnd? {
    var multiTouch = false
    var last: PointerInputChange = down
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.size > 1) multiTouch = true
        val change = event.changes.firstOrNull { it.id == down.id }
        if (change != null) last = change
    } while (change != null && change.pressed)
    if (multiTouch) return null
    val delta = last.position - down.position
    return SwipeEnd(delta.x, delta.y, quick = last.uptimeMillis - down.uptimeMillis < 600)
}
