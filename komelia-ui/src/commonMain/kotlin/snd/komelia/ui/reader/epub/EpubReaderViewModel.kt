// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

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
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.settings.EpubReaderSettingsRepository
import snd.komelia.settings.model.EpubReaderType.KOMGA_EPUB
import snd.komelia.settings.model.EpubReaderType.TTSU_EPUB
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.platform.PlatformType
import snd.komga.client.book.KomgaBookId
import snd.webview.KomeliaWebview

class EpubReaderViewModel(
    private val bookId: KomgaBookId,
    private val book: KomeliaBook?,
    private val markReadProgress: Boolean,
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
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
) : StateScreenModel<LoadState<EpubReaderState>>(LoadState.Uninitialized) {
    /** fork: whether the book opens from a downloaded copy; null until worked out. */
    val loadingLocalCopy = MutableStateFlow<Boolean?>(null)

    /** Loads again after a failure. */
    suspend fun reload(navigator: Navigator) {
        if (state.value is LoadState.Error) mutableState.value = LoadState.Uninitialized
        initialize(navigator)
    }

    suspend fun initialize(navigator: Navigator) {
        when (val state = state.value) {
            LoadState.Loading, is LoadState.Error -> {}
            is LoadState.Success<EpubReaderState> -> state.value.initialize(navigator)
            LoadState.Uninitialized -> {
                loadingLocalCopy.value = bookApi.isContentLocal(bookId)
                // fork: the last book opened, for Appearance's preview
                settingsRepository.putLastOpenedBookId(bookId.value)

                when (epubSettingsRepository.getReaderType().first()) {
                    KOMGA_EPUB -> {
                        val komgaState = KomgaEpubReaderState(
                            bookId = bookId,
                            book = book,
                            bookApi = bookApi,
                            seriesApi = seriesApi,
                            readListApi = readListApi,
                            serverUrl = serverUrl,
                            notifications = notifications,
                            markReadProgress = markReadProgress,
                            epubSettingsRepository = epubSettingsRepository,
                            windowState = windowState,
                            platformType = platformType,
                            coroutineScope = screenModelScope,
                            bookSiblingsContext = bookSiblingsContext,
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
                            notifications = notifications,
                            markReadProgress = markReadProgress,
                            serverUrl = serverUrl,
                            epubSettingsRepository = epubSettingsRepository,
                            fontsRepository = fontsRepository,
                            windowState = windowState,
                            platformType = platformType,
                            coroutineScope = screenModelScope,
                            bookSiblingsContext = bookSiblingsContext,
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
    }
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