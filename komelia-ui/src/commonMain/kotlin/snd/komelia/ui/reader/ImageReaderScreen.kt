// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.reader.image.common.LocalReaderKeys
import snd.komelia.ui.reader.image.common.PageTurning
import snd.komelia.ui.reader.image.common.ReaderKeys
import snd.komelia.ui.reader.image.common.rememberReaderHint
import snd.komelia.ui.settings.offline.downloads.rememberMeteredNetworkCheck
import snd.komelia.ui.reader.image.common.LocalReaderIsLocalCopy
import snd.komelia.ui.reader.image.common.LocalReaderIsLocalLibrary
import snd.komelia.ui.reader.image.common.LocalReaderLibraryId
import androidx.compose.runtime.produceState
import androidx.compose.runtime.CompositionLocalProvider
import snd.komelia.ui.heartbeat.LocalServerAvailability
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.zIndex
import cafe.adriel.voyager.core.model.rememberScreenModel
import androidx.compose.ui.platform.LocalWindowInfo
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.LoadState.Success
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_downloading
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.komga.api.model.canBeRead
import snd.komelia.komga.api.model.isReadAsPictures
import snd.komelia.ui.LocalNotifications
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.color.view.ColorCorrectionScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.EscapeHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.canIntegrateWithSystemBar
import snd.komelia.ui.reader.image.ReaderViewModel
import snd.komelia.ui.reader.image.fileVersion
import snd.komelia.ui.reader.image.common.ReaderContent
import snd.komga.client.book.KomgaBookId
import kotlin.random.Random

fun readerScreen(
    book: KomeliaBook,
    markReadProgress: Boolean,
    bookSiblingsContext: BookSiblingsContext? = null,
): Screen {
    val context = bookSiblingsContext ?: BookSiblingsContext.Series
    return when {
        // fork: this used to end the app
        !book.canBeRead -> UnreadableBookScreen(
            bookId = book.id,
            bookSiblingsContext = context,
            markReadProgress = markReadProgress,
            book = book
        )

        book.isReadAsPictures -> {
            ImageReaderScreen(
                bookId = book.id,
                markReadProgress = markReadProgress,
                bookSiblingsContext = context
            )
        }

        else -> EpubScreen(
            bookId = book.id,
            bookSiblingsContext = context,
            markReadProgress = markReadProgress,
            book = book
        )
    }
}

class ImageReaderScreen(
    private val bookId: KomgaBookId,
    private val bookSiblingsContext: BookSiblingsContext,
    private val markReadProgress: Boolean = true,
) : Screen {
    /**
     * fork (25 Dec): its own for every opening. One book in place of another ([ReaderState.openAnew]) had the same key:
     * the new one took over what the old one had saved, and was closed along with it.
     */
    override val key: ScreenKey = "reader-${bookId.value}-${Random.nextLong()}"

    @Composable
    override fun Content() {
        val coroutineScope = rememberCoroutineScope()
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val vm = rememberScreenModel(bookId.value) {
            viewModelFactory.getBookReaderViewModel(
                navigator = navigator,
                markReadProgress = markReadProgress,
                bookSiblingsContext = bookSiblingsContext
            )
        }

        // Known limitation: this would better be outside of composition, but there is no proper multiplatform
        // way to do it in the view model.
        // restore current book when app process is killed in background on Android
        var currentBookId by rememberSaveable { mutableStateOf(bookId.value) }
        val outdatedCopyCheck = remember { viewModelFactory.getOutdatedCopyCheck() }
        val outdatedCopyPrompt = rememberOutdatedCopyPrompt()
        val notifications = LocalNotifications.current
        val unavailableGuard = rememberUnavailableBookGuard()
        // moving on to the next book inside the reader gets the same newer-version check as opening one
        val isMetered = rememberMeteredNetworkCheck()
        LaunchedEffect(vm) {
            vm.readerState.isMetered = isMetered
            vm.readerState.beforeNextBook = { next ->
                val outdated = outdatedCopyCheck?.findOutdatedCopy(next.id)
                if (outdated != null && outdatedCopyPrompt.ask() == OutdatedCopyChoice.DOWNLOAD_UPDATE) {
                    outdatedCopyCheck.downloadUpdate(outdated)
                    notifications.add(AppNotification.Normal(getString(Res.string.reader_outdated_copy_downloading)))
                    onExit(navigator, outdated)
                    false
                } else true
            }
        }
        LaunchedEffect(Unit) {
            val bookId = KomgaBookId(currentBookId)
            // ask before loading anything; not again when returning to an already loaded reader
            if (vm.readerState.state.value == LoadState.Uninitialized) {
                // not downloaded and the server is down: explain instead of failing with a connection error
                if (unavailableGuard.blocks(bookId)) return@LaunchedEffect
                val outdated = outdatedCopyCheck?.findOutdatedCopy(bookId)
                if (outdated != null && outdatedCopyPrompt.ask() == OutdatedCopyChoice.DOWNLOAD_UPDATE) {
                    outdatedCopyCheck.downloadUpdate(outdated)
                    notifications.add(AppNotification.Normal(getString(Res.string.reader_outdated_copy_downloading)))
                    onExit(navigator, outdated)
                    return@LaunchedEffect
                }
            }
            vm.initialize(bookId)
            // also when it only loads at a second try
            val book = vm.readerState.booksState.filterNotNull().first().currentBook
            if (!book.isReadAsPictures) {
                navigator.replace(
                    readerScreen(
                        book = book,
                        bookSiblingsContext = bookSiblingsContext,
                        markReadProgress = markReadProgress
                    )
                )
            }
            vm.readerState.booksState.filterNotNull()
                .collect { currentBookId = it.currentBook.id.value }
        }

        val isInFront = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(isInFront) { if (isInFront) vm.readerState.onInFront() }

        // lets the server-down dialog hold off while this is a downloaded book
        val serverAvailability = LocalServerAvailability.current
        DisposableEffect(currentBookId, serverAvailability) {
            val id = KomgaBookId(currentBookId)
            serverAvailability?.readingBookId?.value = id
            onDispose { serverAvailability?.readingBookId?.compareAndSet(id, null) }
        }

        val vmState = vm.readerState.state.collectAsState(Dispatchers.Main.immediate)
        val currentBook = vm.readerState.booksState.collectAsState().value?.currentBook

        val isLocalLibrary = produceState(false, currentBook?.libraryId) {
            value = currentBook?.let { viewModelFactory.isLocalLibrary(it.libraryId) } ?: false
        }.value

        // loading or failed: the reader itself, which handles Back, isn't there yet
        if (vmState.value !is Success) {
            BackPressHandler { exitToBook(navigator, currentBook) }
            EscapeHandler { exitToBook(navigator, currentBook) }
        }

        Column {
            PlatformTitleBar(Modifier.zIndex(10f), false) {
                if (canIntegrateWithSystemBar()) {
                    val isFullscreen = LocalWindowState.current.isFullscreen.collectAsState(false)
                    if (currentBook != null && !isFullscreen.value) {
                        TitleBarContent(
                            title = currentBook.metadata.title,
                            onExit = { onExit(navigator, currentBook) }
                        )
                    }
                }
            }

            when (val result = vmState.value) {
                is LoadState.Error -> ErrorContent(
                    exception = result.exception,
                    onExit = { exitToBook(navigator, currentBook) },
                    onReload = { coroutineScope.launch { vm.initialize(KomgaBookId(currentBookId)) } }
                )

                LoadState.Loading, LoadState.Uninitialized ->
                    LoadIndicator(
                        isLocalCopy = vm.readerState.isLocalCopy.collectAsState().value
                            .takeIf { vm.readerState.isLocalCopyKnown.collectAsState().value }
                    )
                is Success -> CompositionLocalProvider(
                    LocalReaderIsLocalCopy provides vm.readerState.isLocalCopy.collectAsState().value
                        .takeIf { vm.readerState.isLocalCopyKnown.collectAsState().value },
                    LocalReaderIsLocalLibrary provides isLocalLibrary,
                    LocalReaderLibraryId provides currentBook?.libraryId?.value,
                ) { ReaderScreenContent(vm) }
            }
        }
        OutdatedCopyDialog(outdatedCopyPrompt)
        val loadError = (vmState.value as? LoadState.Error)?.exception
        LaunchedEffect(loadError) {
            // outside this effect, which loading again ends
            if (loadError != null) coroutineScope.launch {
                // the book on screen, which isn't the first one opened once read on from there
                val failedBook = KomgaBookId(currentBookId)
                unavailableGuard.onLoadError(failedBook, loadError) { vm.initialize(failedBook) }
            }
        }
        LaunchedEffect(vmState.value is Success) { if (vmState.value is Success) unavailableGuard.hide() }
        UnavailableBookDialog(unavailableGuard, onBack = { exitToBook(navigator, currentBook) })
    }

    /** Like [onExit], but never a no-op: without a screen to return to, opens the book page. */
    private fun exitToBook(navigator: Navigator, book: KomeliaBook?) {
        when {
            navigator.lastItem !== this -> Unit // left already: a key pressed twice
            navigator.canPop -> navigator.pop()
            book != null -> navigator.replace(MainScreen(bookScreen(book)))
            else -> navigator.replace(MainScreen(BookScreen(bookId, bookSiblingsContext)))
        }
    }

    @Composable
    fun ReaderScreenContent(vm: ReaderViewModel) {
        val navigator = LocalNavigator.currentOrThrow
        // fork (23 Dec): keys and a mouse: only on a computer
        val pageTurning = LocalViewModelFactory.current.pageTurning.takeIf { LocalPlatform.current == DESKTOP }
        val gamerMode = pageTurning?.gamerMode?.collectAsState(false)?.value ?: false

        CompositionLocalProvider(LocalReaderKeys provides ReaderKeys(gamerMode)) { Reader(vm, navigator, pageTurning) }
    }

    @Composable
    private fun Reader(vm: ReaderViewModel, navigator: Navigator, pageTurning: PageTurning?) {
        ReaderContent(
            hint = rememberReaderHint(pageTurning),
            commonReaderState = vm.readerState,
            pagedReaderState = vm.pagedReaderState,
            continuousReaderState = vm.continuousReaderState,
            panelsReaderState = vm.panelsReaderState,
            screenScaleState = vm.screenScaleState,
            onnxRuntimeSettingsState = vm.onnxRuntimeSettingsState,
            isColorCorrectionActive = vm.colorCorrectionIsActive.collectAsState(false).value,
            onColorCorrectionClick = {
                vm.readerState.booksState.value?.currentBook?.let { book ->
                    val page = vm.readerState.readProgressPage.value
                    val version = book.fileVersion(vm.readerState.isLocalCopy.value)
                    navigator push ColorCorrectionScreen(book.id, page, version)
                }
            },
            onExit = { onExit(navigator, vm.readerState.booksState.value?.currentBook) }
        )
    }

    @Composable
    private fun LoadIndicator(isLocalCopy: Boolean?) {
        var showLoadIndicator by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(100)
            showLoadIndicator = true
        }

        if (showLoadIndicator)
            Box(
                contentAlignment = Alignment.TopStart,
                modifier = Modifier.fillMaxSize()
            ) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.tertiary.copy(alpha = .3f),
                    modifier = Modifier.scale(scaleX = 1f, scaleY = 3f).fillMaxWidth()
                )
                // where the pages come from: the tablet for a downloaded copy, the cloud when streaming
                if (isLocalCopy != null) {
                    BookSourceIcon(isLocal = isLocalCopy, modifier = Modifier.align(Alignment.Center))
                }
            }

    }

    private fun onExit(navigator: Navigator, book: KomeliaBook?) {
        if (navigator.lastItem !== this) return // left already: a key pressed twice
        if (navigator.canPop) {
            navigator.pop()
        } else if (book != null) {
            navigator.replace(MainScreen(bookScreen(book)))
        }
    }
}
