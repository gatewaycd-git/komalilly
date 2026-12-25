// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_webview_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_webview_not_started
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.epub_webview_other_is_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import snd.komelia.AppNotifications
import snd.komelia.AppWindowState
import snd.komelia.fonts.UserFontsRepository
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.model.EpubReaderType
import snd.komelia.settings.model.EpubReaderType.KOMGA_EPUB
import snd.komelia.settings.model.EpubReaderType.TTSU_EPUB
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.platform.PlatformType
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.book.R2Device
import snd.komga.client.book.R2Progression
import kotlin.time.Clock
import kotlin.time.Instant
import snd.komga.client.sse.KomgaEvent
import snd.komelia.AppNotification
import snd.komelia.ui.reader.OpenBookWatch
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_book_file_replaced_reopen
import kotlinx.coroutines.flow.emptyFlow
import snd.webview.WebviewFailure
import snd.webview.embeddedBrowser
import snd.webview.KomeliaWebview

class EpubReaderViewModel(
    private var bookId: KomgaBookId,
    private var book: KomeliaBook?,
    private val markReadProgress: Boolean,
    private val bookApi: KomgaBookApi,
    private val readListApi: KomgaReadListApi,
    private val settingsRepository: CommonSettingsRepository,
    private val epubSettingsRepository: EpubReaderSettingsRepository,
    private val fontsRepository: UserFontsRepository,
    private val notifications: AppNotifications,
    private val windowState: AppWindowState,
    private val platformType: PlatformType,
    private val bookSiblingsContext: BookSiblingsContext,
    /** fork (several servers): the address of the book's own server */
    private val serverUrl: Flow<String>,
    private val komgaEvents: Flow<KomgaEvent> = emptyFlow(),
    private val isLocalLibrary: suspend (KomgaLibraryId) -> Boolean = { false },
) : StateScreenModel<LoadState<EpubReaderState>>(LoadState.Uninitialized) {
    /** fork: whether the book opens from a downloaded copy; null until worked out. */
    val loadingLocalCopy = MutableStateFlow<Boolean?>(null)
    private var watching = false

    /**
     * fork (12 Dec): the file of the book being read is gone, or another one: said once. The reader page has the old
     * file's contents and places, so the new file is read by opening the book again.
     */
    private fun watchBook() {
        if (watching) return
        watching = true
        var openedAs: KomeliaBook? = null
        OpenBookWatch(
            bookApi = bookApi,
            events = komgaEvents,
            notifications = notifications,
            current = {
                val read = (state.value as? LoadState.Success)?.value?.book?.value
                // told of a newer file already: that one is what further changes are measured against
                openedAs?.takeIf { it.id == read?.id } ?: read
            },
            isLocalLibrary = isLocalLibrary,
            onChange = { change ->
                val isNew = !change.isBack
                openedAs = change.book
                if (isNew) notifications.add(
                    AppNotification.Normal(getString(Res.string.reader_book_file_replaced_reopen))
                )
                false
            },
        ).start(screenModelScope)
    }

    /** The book's page ended by itself; the place read up to was saved while reading. */
    fun onWebviewGone() = failWith(Res.string.epub_webview_gone)

    /** There is no page for the book. */
    fun onWebviewFailed(failure: WebviewFailure) = failWith(
        when (failure) {
            WebviewFailure.NOT_STARTED -> Res.string.epub_webview_not_started
            WebviewFailure.OTHER_IS_OPEN -> Res.string.epub_webview_other_is_open
        }
    )

    /** fork (25 Dec): the book's contents or place can't be had: nobody was told, and the page went on waiting. */
    private fun onLoadFailed(error: Throwable) {
        rememberBookRead()
        mutableState.value = LoadState.Error(error)
    }

    /** The book read by now, for loading again: the reader goes on to the next ones by itself. */
    private fun rememberBookRead() {
        (state.value as? LoadState.Success)?.value?.book?.value?.let {
            book = it
            bookId = it.id
        }
    }

    private fun failWith(message: StringResource) {
        rememberBookRead()
        screenModelScope.launch {
            mutableState.value = LoadState.Error(EpubBrowserException(getString(message)))
        }
    }

    /** Loads again after a failure; nothing when that is being done already. */
    suspend fun reload(navigator: Navigator) {
        if (state.value !is LoadState.Error) return
        mutableState.value = LoadState.Uninitialized
        initialize(navigator)
    }

    suspend fun initialize(navigator: Navigator) {
        when (val state = state.value) {
            LoadState.Loading, is LoadState.Error -> {}
            is LoadState.Success<EpubReaderState> -> state.value.initialize(navigator)
            LoadState.Uninitialized -> open(navigator)
        }
    }

    private suspend fun open(navigator: Navigator) {
        watchBook()
        loadingLocalCopy.value = bookApi.isContentLocal(bookId)
        // fork: the last book opened, for Appearance's preview
        settingsRepository.putLastOpenedBookId(bookId.value)

        val browser = embeddedBrowser()
        val readerType = readerForBook(epubSettingsRepository.getReaderType().first(), browser) {
            bookApi.getWebPubManifest(bookId)
        }
        try {
            checkEpubBrowser(readerType, browser)
            recordOpening()
            openWith(readerType, navigator)
        } catch (e: EpubBrowserException) {
            mutableState.value = LoadState.Error(e)
        }
    }

    /**
     * fork (14 Dec): opening a book is reading it ([saveOpeningPlace]). Done before the reader page opens, so it can't
     * come after a place the page saves. When it can't be saved, that is said, as for a page turn, and the book opens
     * all the same.
     */
    private suspend fun recordOpening() {
        if (!markReadProgress) return
        notifications.runCatchingToNotifications {
            val opened = book ?: bookApi.getOne(bookId).also { book = it }
            saveOpeningPlace(bookApi, opened)
        }
    }

    private suspend fun openWith(readerType: EpubReaderType, navigator: Navigator) {
        when (readerType) {
            KOMGA_EPUB -> {
                val komgaState = KomgaEpubReaderState(
                    bookId = bookId,
                    book = book,
                    bookApi = bookApi,
                    readListApi = readListApi,
                    serverUrl = serverUrl,
                    notifications = notifications,
                    markReadProgress = markReadProgress,
                    epubSettingsRepository = epubSettingsRepository,
                    windowState = windowState,
                    platformType = platformType,
                    coroutineScope = screenModelScope,
                    bookSiblingsContext = bookSiblingsContext,
                    onLoadFailed = ::onLoadFailed,
                )
                komgaState.initialize(navigator)
                when (val res = komgaState.state.value) {
                    is LoadState.Error -> mutableState.value = LoadState.Error(res.exception)
                    is LoadState.Success<Unit> -> mutableState.value = LoadState.Success(komgaState)
                    LoadState.Loading, LoadState.Uninitialized ->
                        error("Unreachable. failed to initialize komga epub reader")
                }
            }

            TTSU_EPUB -> {
                val ttsuState = TtsuReaderState(
                    bookId = bookId,
                    book = book,
                    bookApi = bookApi,
                    readListApi = readListApi,
                    notifications = notifications,
                    markReadProgress = markReadProgress,
                    serverUrl = serverUrl,
                    epubSettingsRepository = epubSettingsRepository,
                    fontsRepository = fontsRepository,
                    windowState = windowState,
                    platformType = platformType,
                    coroutineScope = screenModelScope,
                    bookSiblingsContext = bookSiblingsContext,
                    onLoadFailed = ::onLoadFailed,
                )
                ttsuState.initialize(navigator)
                when (val res = ttsuState.state.value) {
                    is LoadState.Error -> mutableState.value = LoadState.Error(res.exception)
                    is LoadState.Success<Unit> -> mutableState.value = LoadState.Success(ttsuState)
                    LoadState.Loading, LoadState.Uninitialized ->
                        error("Unreachable. failed to initialize ttsu epub reader")
                }
            }
        }
    }
}

/** The device a place saved on opening a book is told as; the same as the TTSU reader's. */
private val OPENED_HERE = R2Device("unused", "Komelia")

/**
 * fork (14 Dec): the place of an EPUB [book] being opened, saved now, so it comes first in Keep reading at once, not
 * only after the place moves: the place it had, with the time of [now], or the start of a book not begun. A finished
 * book is left as it is (saving a place in it would unmark it), and so is a place kept only as a page number.
 */
internal suspend fun saveOpeningPlace(bookApi: KomgaBookApi, book: KomeliaBook, now: Instant = Clock.System.now()) {
    if (book.media.mediaProfile != MediaProfile.EPUB) return
    if (book.readProgress?.completed == true) return
    val saved = bookApi.getReadiumProgression(book.id)
    val progression = when {
        saved == null -> bookApi.getReadiumPositions(book.id).positions.firstOrNull()
            ?.let { start -> R2Progression(modified = now, device = OPENED_HERE, locator = start) }
        // sent back as it is, a place without a chapter would put the reader at the start
        saved.locator.href.isEmpty() -> null
        else -> saved.copy(modified = now)
    }
    if (progression != null) bookApi.updateReadiumProgression(book.id, progression)
}

interface EpubReaderState {
    val state: StateFlow<LoadState<Unit>>
    val book: StateFlow<KomeliaBook?>
    suspend fun initialize(navigator: Navigator)
    fun onWebviewCreated(webview: KomeliaWebview)

    /** The app's current colours, for the web reader's controls (fork: EPUB reader follows the theme). */
    var appTheme: snd.komelia.ui.Theme?
    fun onBackButtonPress()
    fun closeWebview()
}