// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import snd.komelia.ui.LocalTheme
import snd.komelia.ui.heartbeat.LocalServerAvailability
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_outdated_copy_downloading
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.ui.LocalNotifications
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.MainScreen
import snd.komelia.ui.book.BookScreen
import snd.komelia.ui.book.bookScreen
import snd.komelia.ui.common.components.ErrorContent
import snd.komelia.ui.common.components.LoadingMaxSizeIndicator
import snd.komelia.ui.platform.BackPressHandler
import snd.komelia.ui.platform.EscapeHandler
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.canIntegrateWithSystemBar
import snd.komelia.ui.reader.epub.EpubContent
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import kotlin.jvm.Transient
import kotlin.random.Random

class EpubScreen(
    private val bookId: KomgaBookId,
    private val bookSiblingsContext: BookSiblingsContext,
    private val markReadProgress: Boolean = true,
    @Transient
    private val book: KomeliaBook? = null,
) : Screen {

    /**
     * fork (25 Dec): its own for every opening, as [ImageReaderScreen.key]: Komga's reader goes on to other books by
     * itself, and one opened from there may be the one this was opened with.
     */
    override val key: ScreenKey = "epub-${bookId.value}-${Random.nextLong()}"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModelFactory = LocalViewModelFactory.current
        val windowState = LocalWindowState.current
        val vm = rememberScreenModel(bookId.value) {
            viewModelFactory.getEpubReaderViewModel(
                bookId = bookId,
                bookSiblingsContext = bookSiblingsContext,
                book = book,
                markReadProgress = markReadProgress,
                windowState = windowState,
            )
        }
        // lets the server-down dialog hold off while this is a downloaded book
        val serverAvailability = LocalServerAvailability.current
        DisposableEffect(bookId, serverAvailability) {
            serverAvailability?.readingBookId?.value = bookId
            onDispose { serverAvailability?.readingBookId?.compareAndSet(bookId, null) }
        }
        val outdatedCopyCheck = remember { viewModelFactory.getOutdatedCopyCheck() }
        val outdatedCopyPrompt = rememberOutdatedCopyPrompt()
        val notifications = LocalNotifications.current
        val unavailableGuard = rememberUnavailableBookGuard()
        val coroutineScope = rememberCoroutineScope()
        LaunchedEffect(bookId) {
            // ask before loading anything; not again when returning to an already loaded reader
            if (vm.state.value == LoadState.Uninitialized) {
                // not downloaded and the server is down: explain instead of failing with a connection error
                if (unavailableGuard.blocks(bookId)) return@LaunchedEffect
                val outdated = outdatedCopyCheck?.findOutdatedCopy(bookId)
                if (outdated != null && outdatedCopyPrompt.ask() == OutdatedCopyChoice.DOWNLOAD_UPDATE) {
                    outdatedCopyCheck.downloadUpdate(outdated)
                    notifications.add(AppNotification.Normal(getString(Res.string.reader_outdated_copy_downloading)))
                    if (navigator.canPop) navigator.pop()
                    else navigator.replaceAll(
                        MainScreen(bookScreen(book = outdated, bookSiblingsContext = bookSiblingsContext))
                    )
                    return@LaunchedEffect
                }
            }
            vm.initialize(navigator)
            val state = vm.state.value
            if (state is LoadState.Success) {
                val book = state.value.book.value
                if (book != null && book.media.mediaProfile != MediaProfile.EPUB) {
                    navigator.replace(readerScreen(book, markReadProgress))
                }
            }
        }

        val state = vm.state.collectAsState().value
        val backToBook: () -> Unit = {
            if (navigator.canPop) navigator.pop()
            else navigator.replaceAll(
                MainScreen(
                    book?.let { bookScreen(book = it, bookSiblingsContext = bookSiblingsContext) }
                        ?: BookScreen(bookId = bookId, bookSiblingsContext = bookSiblingsContext)
                )
            )
        }
        Column {
            PlatformTitleBar(applyInsets = false) {
                if (canIntegrateWithSystemBar()) {
                    val isFullscreen = LocalWindowState.current.isFullscreen.collectAsState(false)
                    if (state is LoadState.Success && !isFullscreen.value) {
                        val book = state.value.book.collectAsState().value
                        TitleBarContent(
                            title = book?.metadata?.title ?: "",
                            onExit = { state.value.closeWebview() }
                        )
                    }
                }
            }
            val theme = LocalTheme.current
            when (state) {
                LoadState.Loading, LoadState.Uninitialized -> {
                    val isLocalCopy = vm.loadingLocalCopy.collectAsState().value
                    Box(Modifier.fillMaxSize()) {
                        LoadingMaxSizeIndicator()
                        // where the book comes from: the tablet for a downloaded copy, the cloud when streaming
                        if (isLocalCopy != null) BookSourceIcon(
                            isLocal = isLocalCopy,
                            modifier = Modifier.align(Alignment.Center).padding(top = 96.dp)
                        )
                    }
                }
                is LoadState.Error -> ErrorContent(
                    exception = state.exception,
                    onExit = backToBook,
                    onReload = { coroutineScope.launch { vm.reload(navigator) } },
                )

                is LoadState.Success -> EpubContent(
                    onWebviewCreated = {
                        state.value.appTheme = theme // the web reader asks for it while loading
                        state.value.onWebviewCreated(it)
                    },
                    onBackButtonPress = state.value::onBackButtonPress,
                    onWebviewGone = vm::onWebviewGone,
                    onWebviewFailed = vm::onWebviewFailed,
                )
            }
        }
        OutdatedCopyDialog(outdatedCopyPrompt)
        val loadError = (state as? LoadState.Error)?.exception
        // the reader hides the system's bars when it opens and shows them again when it closes; left in any other way
        // (Back while it loads, its page ended by Android) they stayed hidden in the whole app
        val platform = LocalPlatform.current
        val showSystemBars = { if (platform == PlatformType.MOBILE) windowState.setFullscreen(false) }
        DisposableEffect(Unit) { onDispose { showSystemBars() } }
        LaunchedEffect(loadError) {
            if (loadError != null) showSystemBars()
            // outside this effect, which loading again ends
            if (loadError != null) coroutineScope.launch {
                unavailableGuard.onLoadError(bookId, loadError) { vm.reload(navigator) }
            }
        }
        // loading or failed: the reader itself, which handles Back, isn't there yet
        if (state !is LoadState.Success) BackPressHandler { backToBook() }
        // while its page has the keyboard, the page does it
        EscapeHandler { if (state is LoadState.Success) state.value.onBackButtonPress() else backToBook() }
        LaunchedEffect(state is LoadState.Success) { if (state is LoadState.Success) unavailableGuard.hide() }
        UnavailableBookDialog(unavailableGuard, onBack = { backToBook() })
    }

}