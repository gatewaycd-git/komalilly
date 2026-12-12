// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import cafe.adriel.voyager.navigator.Navigator
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode.Companion.NotFound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.color.repository.BookColorCorrectionRepository
import snd.komelia.image.ReaderImage.PageId
import snd.komelia.image.ReduceKernel
import snd.komelia.image.UpsamplingMode
import snd.komelia.image.availableReduceKernels
import snd.komelia.image.availableUpsamplingModes
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ReaderFlashColor
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.MainScreen
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.platform.CommonParcelable
import snd.komelia.ui.platform.CommonParcelize
import snd.komelia.ui.platform.CommonParcelizeRawValue
import snd.komelia.ui.series.SeriesScreen
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.common.KomgaReadingDirection

typealias SpreadIndex = Int


private val logger = KotlinLogging.logger("snd.komelia.ui.reader.image.ReaderState")

private const val NEXT_LOOKUP_FAILED =
    "The server can't be reached, so the book after this one can't be found yet. This book reads on as normal."
private const val PREVIOUS_LOOKUP_FAILED =
    "The server can't be reached, so the book before this one can't be found yet. This book reads on as normal."

class ReaderState(
    private val bookApi: KomgaBookApi,
    private val seriesApi: KomgaSeriesApi,
    private val readListApi: KomgaReadListApi,
    private val navigator: Navigator,
    private val appNotifications: AppNotifications,
    private val readerSettingsRepository: ImageReaderSettingsRepository,
    private val currentBookId: MutableStateFlow<KomgaBookId?>,
    private val markReadProgress: Boolean,
    private val stateScope: CoroutineScope,
    private val bookSiblingsContext: BookSiblingsContext,
    private val colorCorrectionRepository: BookColorCorrectionRepository,
    val pageChangeFlow: SharedFlow<Unit>,
) {
    private val previewLoadScope = CoroutineScope(Dispatchers.Default.limitedParallelism(1) + SupervisorJob())
    val state = MutableStateFlow<LoadState<Unit>>(LoadState.Uninitialized)
    /** Whether the current book's content is read from a downloaded copy rather than streamed. */
    val isLocalCopy = MutableStateFlow(false)
    /** fork: [isLocalCopy] has been worked out for the book being opened (the load screen shows its icon only then). */
    val isLocalCopyKnown = MutableStateFlow(false)
    val expandImageSettings = MutableStateFlow(false)

    val booksState = MutableStateFlow<BookState?>(null)

    init {
        // next/previous book navigation replaces booksState without going through initialize()
        booksState
            .map { it?.currentBook?.id }
            .filterNotNull()
            .distinctUntilChanged()
            .onEach { isLocalCopy.value = bookApi.isContentLocal(it) }
            .launchIn(stateScope)
    }

    /** Re-checks the content source, e.g. after a failed local read switched the book to streaming. */
    fun refreshIsLocalCopy() {
        val bookId = booksState.value?.currentBook?.id ?: return
        stateScope.launch { isLocalCopy.value = bookApi.isContentLocal(bookId) }
    }
    val series = MutableStateFlow<KomeliaSeries?>(null)

    val readerType = MutableStateFlow(ReaderType.PAGED)
    val imageStretchToFit = MutableStateFlow(true)
    val cropBorders = MutableStateFlow(false)
    val readProgressPage = MutableStateFlow(1)

    val upsamplingMode = MutableStateFlow(UpsamplingMode.NEAREST)
    val downsamplingKernel = MutableStateFlow(ReduceKernel.NEAREST)
    val linearLightDownsampling = MutableStateFlow(false)
    val availableUpsamplingModes = availableUpsamplingModes()
    val availableDownsamplingKernels = availableReduceKernels()

    val flashOnPageChange = MutableStateFlow(false)
    val flashDuration = MutableStateFlow(100L)
    val flashEveryNPages = MutableStateFlow(1)
    val flashWith = MutableStateFlow(ReaderFlashColor.BLACK)

    val volumeKeysNavigation = MutableStateFlow(false)
    val preloadDownloaded = MutableStateFlow(true)
    val swipeToTurnPages = MutableStateFlow(true)
    val controlsByDoubleTap = MutableStateFlow(false)

    /**
     * How many pages (or spreads) ahead to preload: more for a book read from the device, where it costs no
     * server requests; 2 when streaming (fork, 10 Dec: was 1, which left a quick second tap waiting for a whole page),
     * still easy on the server and at most a page more downloaded than read when you stop.
     */
    fun preloadAhead(): Int = if (preloadDownloaded.value && isLocalCopy.value) 4 else 2

    /**
     * fork: how many pages (or spreads) ahead to fetch, whether drawn already or not: two more than [preloadAhead]
     * when streaming, so that quick turns seldom meet a page still on its way. A fetched page that isn't drawn takes
     * next to no memory. Not on mobile data, where pages never read could cost money.
     */
    fun fetchAhead(): Int = if (isLocalCopy.value || isMetered()) preloadAhead() else preloadAhead() + 2

    /** fork: whether the connection is one to go easy on (mobile data); set by the reader screen. */
    var isMetered: () -> Boolean = { false }

    val pixelDensity = MutableStateFlow<Density?>(null)

    suspend fun initialize(bookId: KomgaBookId) {
        upsamplingMode.value = readerSettingsRepository.getUpsamplingMode().first()
        downsamplingKernel.value = readerSettingsRepository.getDownsamplingKernel().first()
        linearLightDownsampling.value = readerSettingsRepository.getLinearLightDownsampling().first()

        imageStretchToFit.value = readerSettingsRepository.getStretchToFit().first()
        cropBorders.value = readerSettingsRepository.getCropBorders().first()
        flashOnPageChange.value = readerSettingsRepository.getFlashOnPageChange().first()
        flashDuration.value = readerSettingsRepository.getFlashDuration().first()
        flashEveryNPages.value = readerSettingsRepository.getFlashEveryNPages().first()
        flashWith.value = readerSettingsRepository.getFlashWith().first()
        volumeKeysNavigation.value = readerSettingsRepository.getVolumeKeysNavigation().first()
        preloadDownloaded.value = readerSettingsRepository.getPreloadDownloaded().first()
        swipeToTurnPages.value = readerSettingsRepository.getSwipeToTurnPages().first()
        controlsByDoubleTap.value = readerSettingsRepository.getControlsByDoubleTap().first()

        appNotifications.runCatchingToNotifications {
            state.value = LoadState.Loading
            val currentBooksState = booksState.value
            if (currentBooksState == null) state.value = LoadState.Loading
            isLocalCopy.value = bookApi.isContentLocal(bookId)
            isLocalCopyKnown.value = true
            val opened = lookUp(bookId)
            booksState.value = BookState(
                currentBook = opened.book,
                currentBookPages = opened.pages,
                previousBook = opened.previous?.first,
                previousBookPages = opened.previous?.second.orEmpty(),
                nextBook = opened.next?.first,
                nextBookPages = opened.next?.second.orEmpty()
            )

            val bookProgress = opened.book.readProgress
            readProgressPage.value = when {
                bookProgress == null || bookProgress.completed -> 1
                else -> bookProgress.page
            }
            currentBookId.value = bookId

            val currentSeries = opened.series
            series.value = currentSeries
            readerType.value = when (currentSeries.metadata.readingDirection) {
                KomgaReadingDirection.LEFT_TO_RIGHT -> ReaderType.PAGED
                KomgaReadingDirection.RIGHT_TO_LEFT -> ReaderType.PAGED
                KomgaReadingDirection.WEBTOON -> ReaderType.CONTINUOUS
                KomgaReadingDirection.VERTICAL, null -> readerSettingsRepository.getReaderType().first()
            }

            state.value = LoadState.Success(Unit)
        }.onFailure { state.value = LoadState.Error(it) }

    }

    private class OpenedBook(
        val book: KomeliaBook,
        val pages: List<PageMetadata>,
        val previous: Pair<KomeliaBook, List<PageMetadata>>?,
        val next: Pair<KomeliaBook, List<PageMetadata>>?,
        val series: KomeliaSeries,
    )

    /**
     * fork: what the reader needs to know before the first page is asked for, all looked up at once. They used to be
     * seven requests one after the other, each waiting for the server in turn: half a second and more away from home.
     */
    private suspend fun lookUp(bookId: KomgaBookId): OpenedBook = coroutineScope {
        val book = async { bookApi.getOne(bookId) }
        val pages = async { loadBookPages(bookId) }
        val previous = async { getPreviousBook(bookId)?.let { it to loadBookPages(it.id) } }
        val next = async { getNextBook(bookId)?.let { it to loadBookPages(it.id) } }
        val series = async { seriesApi.getOneSeries(book.await().seriesId) }
        OpenedBook(book.await(), pages.await(), previous.await(), next.await(), series.await())
    }

    private suspend fun loadBookPages(bookId: KomgaBookId): List<PageMetadata> {
        val pages = bookApi.getBookPages(bookId)

        return pages.map {
            val width = it.width
            val height = it.height
            PageMetadata(
                bookId = bookId,
                pageNumber = it.number,
                size = if (width != null && height != null) IntSize(width, height) else null
            )
        }
    }

    /**
     * fork: the book beyond the one being moved into, with its pages; none when that can't be looked up. The lookup
     * failing (server gone mid-read) used to crash the app as the continuous reader crossed into the next book; now
     * the reader moves on and says the book after can't be found yet.
     */
    private suspend fun siblingOrNone(
        failedNotice: String,
        find: suspend () -> KomeliaBook?,
    ): Pair<KomeliaBook?, List<PageMetadata>> =
        try {
            val book = find()
            book to (if (book != null) loadBookPages(book.id) else emptyList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "couldn't look up the neighbouring book" }
            appNotifications.add(AppNotification.Normal(failedNotice))
            null to emptyList()
        }

    private suspend fun getNextBook(currentBookId: KomgaBookId): KomeliaBook? {
        return try {
            when (bookSiblingsContext) {
                is BookSiblingsContext.ReadList ->
                    readListApi.getBookSiblingNext(bookSiblingsContext.id, currentBookId)

                BookSiblingsContext.Series -> bookApi.getBookSiblingNext(currentBookId)
            }
        } catch (e: ClientRequestException) {
            if (e.response.status != NotFound) throw e
            else null
        }

    }

    private suspend fun getPreviousBook(currentBookId: KomgaBookId): KomeliaBook? {
        return try {
            when (bookSiblingsContext) {
                is BookSiblingsContext.ReadList ->
                    readListApi.getBookSiblingPrevious(bookSiblingsContext.id, currentBookId)

                BookSiblingsContext.Series -> bookApi.getBookSiblingPrevious(currentBookId)
            }
        } catch (e: ClientRequestException) {
            if (e.response.status != NotFound) throw e
            else null
        }

    }

    /**
     * Called before moving on to the next book inside the reader; return false to stay (e.g. the user chose to
     * download a newer version of the next book instead). Set by the reader screen.
     */
    var beforeNextBook: (suspend (KomeliaBook) -> Boolean)? = null

    suspend fun loadNextBook() {
        val booksState = requireNotNull(booksState.value)
        if (booksState.nextBook != null) {
            if (beforeNextBook?.invoke(booksState.nextBook) == false) return
            val (nextBook, nextBookPages) = siblingOrNone(NEXT_LOOKUP_FAILED) { getNextBook(booksState.nextBook.id) }

            // fork (upstream #186): the page first, then the book, as loadPreviousBook does. The other way round, the
            // reader could look for the old book's page in a shorter new book and crash
            readProgressPage.value = 1
            this.booksState.value = BookState(
                currentBook = booksState.nextBook,
                currentBookPages = booksState.nextBookPages,
                previousBook = booksState.currentBook,
                previousBookPages = booksState.currentBookPages,

                nextBook = nextBook,
                nextBookPages = nextBookPages
            )
            onProgressChange(1)
        } else {
            navigator replace MainScreen(
                if (booksState.currentBook.oneshot) OneshotScreen(booksState.currentBook, bookSiblingsContext)
                else SeriesScreen(booksState.currentBook.seriesId)
            )
        }
    }

    suspend fun loadPreviousBook() {
        val booksState = requireNotNull(booksState.value)
        if (booksState.previousBook != null) {
            val (previousBook, previousBookPages) = siblingOrNone(PREVIOUS_LOOKUP_FAILED) {
                getPreviousBook(booksState.previousBook.id)
            }

            readProgressPage.value = booksState.previousBookPages.size
            this.booksState.value = BookState(
                currentBook = booksState.previousBook,
                currentBookPages = booksState.previousBookPages,
                nextBook = booksState.currentBook,
                nextBookPages = booksState.currentBookPages,

                previousBook = previousBook,
                previousBookPages = previousBookPages,
            )
        } else
            appNotifications.add(AppNotification.Normal("You're at the beginning of the book"))
        return
    }

    suspend fun onProgressChange(page: Int) {
        readProgressPage.value = page

        if (markReadProgress) {
            appNotifications.runCatchingToNotifications {
                val currentBook = requireNotNull(booksState.value?.currentBook)
                bookApi.markReadProgress(
                    currentBook.id,
                    KomgaBookReadProgressUpdateRequest(page)
                )
            }
        }
    }

    fun onReaderTypeChange(type: ReaderType) {
        this.readerType.value = type
        stateScope.launch { readerSettingsRepository.putReaderType(type) }
    }

    fun onStretchToFitChange(stretch: Boolean) {
        imageStretchToFit.value = stretch
        stateScope.launch { readerSettingsRepository.putStretchToFit(stretch) }
    }

    fun onStretchToFitCycle() {
        val newValue = !imageStretchToFit.value
        imageStretchToFit.value = newValue
        stateScope.launch { readerSettingsRepository.putStretchToFit(newValue) }
    }

    fun onCropBordersChange(trim: Boolean) {
        cropBorders.value = trim
        stateScope.launch { readerSettingsRepository.putCropBorders(trim) }
    }

    fun onFlashEnabledChange(enabled: Boolean) {
        flashOnPageChange.value = enabled
        stateScope.launch { readerSettingsRepository.putFlashOnPageChange(enabled) }
    }

    fun onFlashDurationChange(duration: Long) {
        flashDuration.value = duration
        stateScope.launch { readerSettingsRepository.putFlashDuration(duration) }
    }

    fun onFlashEveryNPagesChange(pages: Int) {
        flashEveryNPages.value = pages
        stateScope.launch { readerSettingsRepository.putFlashEveryNPages(pages) }
    }

    fun onFlashWithChange(flashWith: ReaderFlashColor) {
        this.flashWith.value = flashWith
        stateScope.launch { readerSettingsRepository.putFlashWith(flashWith) }
    }

    fun onUpsamplingModeChange(mode: UpsamplingMode) {
        upsamplingMode.value = mode
        stateScope.launch { readerSettingsRepository.putUpsamplingMode(mode) }
    }

    fun onDownsamplingKernelChange(kernel: ReduceKernel) {
        downsamplingKernel.value = kernel
        stateScope.launch { readerSettingsRepository.putDownsamplingKernel(kernel) }
    }

    fun onLinearLightDownsamplingChange(linear: Boolean) {
        linearLightDownsampling.value = linear
        stateScope.launch { readerSettingsRepository.putLinearLightDownsampling(linear) }
    }

    fun onColorCorrectionDisable() {
        stateScope.launch {
            booksState.value?.currentBook?.let { colorCorrectionRepository.deleteSettings(it.id) }
        }
    }

    fun onDispose() {
        currentBookId.value = null
        previewLoadScope.cancel()
    }
}

@CommonParcelize
data class PageMetadata(
    val bookId: @CommonParcelizeRawValue KomgaBookId,
    val pageNumber: Int,
    val size: @CommonParcelizeRawValue IntSize?,
) : CommonParcelable {
    fun isLandscape(): Boolean {
        if (size == null) return false
        return size.width > size.height
    }

    fun toPageId() = PageId(bookId.value, pageNumber)
}

data class BookState(
    val currentBook: KomeliaBook,
    val currentBookPages: List<PageMetadata>,
    val previousBook: KomeliaBook?,
    val previousBookPages: List<PageMetadata>,
    val nextBook: KomeliaBook?,
    val nextBookPages: List<PageMetadata>,
)