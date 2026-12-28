// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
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
import snd.komelia.ui.platform.EscapeHandler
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
import snd.komelia.ui.reader.issues.ReaderIssues
import snd.komelia.ui.reader.issues.rememberIssueStripState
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
    val windowState = LocalWindowState.current
    val isFullScreen = windowState.isFullscreen.collectAsState(false)
    if (LocalPlatform.current == MOBILE) {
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

    // fork (25 Dec, 1.1): the covers of the other issues, with the controls. Back, Escape and a tap on the page make
    // them small again first, and close the controls after
    val issueStrip = rememberIssueStripState()
    LaunchedEffect(showSettingsMenu) {
        issueStrip.reset()
        if (showSettingsMenu) commonReaderState.onControlsShown()
    }
    val closeControls = { if (issueStrip.isGrown) issueStrip.shrink() else showSettingsMenu = false }
    val onShowControls = { show: Boolean -> if (show) showSettingsMenu = true else closeControls() }

    val onBack = { if (showSettingsMenu) closeControls() else onExit() }
    BackPressHandler(onBack)
    EscapeHandler(onBack)
    Box(
        Modifier
            .fillMaxSize()
            // black behind the pages unless "Reader follows the theme" is on (Settings > Appearance)
            .background(LocalTheme.current.colors.readerBackground)
            .onSizeChanged {
                screenScaleState.setAreaSize(it)
            }
            .backKey(onBack)
            .onPreviewKeyEvent {
                hint.onKey(it, keys) || showSettingsMenu && issueStrip.onKey(it, way.direction == LayoutDirection.Rtl)
            }
            .focusable()
            .focusRequester(topLevelFocus)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onKeyEvent { event ->
                // fork (24 Dec): first it closes the controls. With nothing to close it leaves full screen, and then
                // the reader: EscapeHandler
                if (event.key == Key.Escape) {
                    val isUsed = showSettingsMenu
                    if (event.type == KeyDown && isUsed) closeControls()
                    return@onKeyEvent isUsed
                }
                if (event.type != KeyUp) return@onKeyEvent false

                var consumed = true
                if (keys.isFullScreen(event)) windowState.setFullscreen(!isFullScreen.value)
                else when (keys.keyOf(event)) {
                    Key.M -> showSettingsMenu = !showSettingsMenu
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
                    onShowSettingsMenuChange = onShowControls,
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
                    onShowSettingsMenuChange = onShowControls,
                    screenScaleState = screenScaleState,
                    continuousReaderState = continuousReaderState,
                    volumeKeysNavigation = volumeKeysNavigation,
                    turns = if (showsTurns) continuousTurnSteps(continuousReaderState, way.words) else null,
                )
            }

            PANELS -> {
                // null for a moment when Panels mode was switched off with it still chosen: the reader goes on to pages
                if (panelsReaderState != null) PanelsReaderContent(
                    showHelpDialog = showHelpDialog,
                    onShowHelpDialogChange = { showHelpDialog = it },
                    showSettingsMenu = showSettingsMenu,
                    onShowSettingsMenuChange = onShowControls,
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
            issues = { modifier, isWide ->
                ReaderIssues(
                    reader = commonReaderState,
                    state = issueStrip,
                    isRightToLeft = way.direction == LayoutDirection.Rtl,
                    isWide = isWide,
                    areaHeight = with(density) { areaSize.value.height.toDp() },
                    modifier = modifier,
                )
            },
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
    // a cover that was clicked has the keys: they are the page's again
    LaunchedEffect(issueStrip.isGrown) {
        if (!issueStrip.isGrown) topLevelFocus.requestFocus()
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
    /** Paged and panel modes: what a sideways swipe turns to. Null: none (continuous mode scrolls instead). */
    swipeTurns: SwipeTurns? = null,
    /** fork (23 Dec): whether a finger that goes up moves the page: then it doesn't open the controls. */
    movesUpwards: () -> Boolean = { false },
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

    val swipe = remember { PageSwipe(coroutineScope) }
    // as it is now, also for a swipe that goes on while the reading direction or a setting changes
    val swipes = rememberUpdatedState(
        ReaderSwipes(
            turns = swipeTurns.takeIf { gestures.swipeToTurnPages && !isSettingsMenuOpen },
            direction = readingDirection,
            onTurn = swipeTurns?.onTurn ?: { forward ->
                coroutineScope.launch { if (forward) onNexPageClick() else onPrevPageClick() }
                Unit
            },
            onSwipeUp = onSettingsMenuToggle.takeIf { gestures.controlsByDoubleTap && !isSettingsMenuOpen },
            movesUpwards = movesUpwards,
        )
    )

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
                if (swipeTurns == null && !gestures.controlsByDoubleTap) Modifier
                else Modifier.readerSwipes(swipe, swipes)
            )
            .then(if (turns == null) Modifier else Modifier.watchedBy(mouse))
            .pointerHoverIcon(
                if (turnsPage(turns, mouse.part, readingDirection)) PointerIcon.Hand else PointerIcon.Default
            ),
        contentAlignment = Alignment.Center
    ) {
        if (swipeTurns == null) content() else SwipedPage(swipe, swipeTurns.inView, content)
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
                if (panelsReaderState != null) {
                    append("\n")
                    append(
                        getString(
                            environment,
                            AppStrings.forReadingDirection(panelsReaderState.readingDirection.value)
                        )
                    )
                }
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
