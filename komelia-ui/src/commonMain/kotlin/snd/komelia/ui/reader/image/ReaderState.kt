// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_next_not_found_yet
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_previous_not_found_yet
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_at_the_beginning
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.StringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import cafe.adriel.voyager.navigator.Navigator
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode.Companion.NotFound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlin.coroutines.cancellation.CancellationException
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.komga.api.model.isReadAsPictures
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
import snd.komelia.komga.api.model.pageReached
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ReaderFlashColor
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.ReaderType
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.LoadState
import snd.komelia.ui.MainScreen
import snd.komelia.offline.opened.OpenedFiles
import snd.komelia.ui.oneshot.OneshotScreen
import snd.komelia.ui.platform.CommonParcelable
import snd.komelia.ui.platform.CommonParcelize
import snd.komelia.ui.platform.CommonParcelizeRawValue
import snd.komelia.ui.series.SeriesScreen
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.sse.KomgaEvent
import snd.komelia.ui.reader.OpenBookChange
import snd.komelia.ui.reader.OpenBookWatch
import snd.komelia.ui.reader.issues.IssueList
import snd.komelia.ui.reader.readerScreen
import kotlin.concurrent.Volatile

typealias SpreadIndex = Int


private val logger = KotlinLogging.logger("snd.komelia.ui.reader.image.ReaderState")

/** Nothing can be said of the book then. */
private val SERVER_IS_AWAY =
    setOf(ErrorKind.NO_ANSWER, ErrorKind.CERTIFICATE, ErrorKind.SIGN_IN_REFUSED, ErrorKind.SIGN_IN_PAGE)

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
    /** fork: what changed on Komga and in the folders on the device, to keep up with the open book's file */
    komgaEvents: Flow<KomgaEvent> = emptyFlow(),
    isLocalLibrary: suspend (KomgaLibraryId) -> Boolean = { false },
) {
    private val previewLoadScope = CoroutineScope(Dispatchers.Default.limitedParallelism(1) + SupervisorJob())
    val state = MutableStateFlow<LoadState<Unit>>(LoadState.Uninitialized)
    /** Whether the current book's content is read from a downloaded copy rather than streamed. */
    val isLocalCopy = MutableStateFlow(false)
    /** fork: [isLocalCopy] has been worked out for the book being opened (the load screen shows its icon only then). */
    val isLocalCopyKnown = MutableStateFlow(false)
    val expandImageSettings = MutableStateFlow(false)

    /** fork (20 Dec): the reading mode was told as the reader opened; turning the device doesn't tell it again. */
    var readerTypeTold = false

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

    // fork (12 Dec): the file of a book open here was replaced, or is gone
    private val bookWatch = OpenBookWatch(
        bookApi = bookApi,
        events = komgaEvents,
        notifications = appNotifications,
        current = { booksState.value?.currentBook },
        neighbours = { booksState.value?.let { listOfNotNull(it.previousBook, it.nextBook) }.orEmpty() },
        isLocalLibrary = isLocalLibrary,
        onChange = ::onBookFileChanged,
    ).also { it.start(stateScope) }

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
                else -> opened.book.pageReached ?: 1
            }
            currentBookId.value = bookId
            // fork (14 Dec): opening a book is reading it: saved now, so it comes first in Keep reading at once, not
            // after a page turn. Not a finished book (that would unmark it), and not on its last page (that would mark
            // it read just by opening it)
            if (bookProgress?.completed != true && readProgressPage.value < opened.pages.size) {
                onProgressChange(readProgressPage.value)
            }

            val currentSeries = opened.series
            series.value = currentSeries
            val keptType = readerSettingsRepository.getReaderType().first()
            readerType.value = when (currentSeries.metadata.readingDirection) {
                // Panels mode is a way of reading pages too: once on, it stays on for these
                KomgaReadingDirection.LEFT_TO_RIGHT,
                KomgaReadingDirection.RIGHT_TO_LEFT ->
                    if (keptType == ReaderType.PANELS) ReaderType.PANELS else ReaderType.PAGED

                KomgaReadingDirection.WEBTOON -> ReaderType.CONTINUOUS
                KomgaReadingDirection.VERTICAL, null -> keptType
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
        val pages = async {
            try {
                loadBookPages(bookId) { book.await() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // another page says so in place of the reader
                if (book.await().isReadAsPictures) throw e
                emptyList()
            }
        }
        val previous = async { getPreviousBook(bookId)?.let { it to pagesBeside(it) } }
        val next = async { getNextBook(bookId)?.let { it to pagesBeside(it) } }
        val series = async { seriesApi.getOneSeries(book.await().seriesId) }
        OpenedBook(book.await(), pages.await(), previous.await(), next.await(), series.await())
    }

    private suspend fun loadBookPages(book: KomeliaBook) = loadBookPages(book.id) { book }

    /**
     * fork: of the book before or after the one read. None when that one can't be read: it no longer keeps the one
     * that can be from opening. Going on to it opens it anew ([openAnew]), and then it says what is wrong.
     */
    private suspend fun pagesBeside(book: KomeliaBook): List<PageMetadata> {
        if (!book.isReadAsPictures) return emptyList()
        return try {
            loadBookPages(book)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (errorKind(e) in SERVER_IS_AWAY) throw e
            logger.warn(e) { "couldn't look up the pages of the neighbouring book" }
            emptyList()
        }
    }

    /** fork (25 Dec, 1.1): the issues that can be jumped to, for the strip of covers. */
    val issueList = IssueList(bookApi, readListApi, bookSiblingsContext, stateScope)

    /** The reader's controls are on screen, and the strip with them. */
    fun onControlsShown() {
        val books = booksState.value ?: return
        issueList.open(books.currentBook, listOfNotNull(books.previousBook, books.currentBook, books.nextBook))
    }

    /** The page [book] was turned to in this reader; null: it wasn't open here. */
    fun turnedTo(book: KomgaBookId): Int? = shownLast.value[book]

    /** To another issue, from the strip. This one keeps its place; the other one opens where it was left. */
    fun jumpTo(book: KomeliaBook) {
        if (book.id == booksState.value?.currentBook?.id) return
        stateScope.launch {
            if (isPageUnsaved) onProgressChange(readProgressPage.value)
            openAnew(book)
        }
    }

    private fun openAnew(book: KomeliaBook) {
        navigator.replace(readerScreen(book, markReadProgress, bookSiblingsContext))
    }

    private suspend fun loadBookPages(bookId: KomgaBookId, book: suspend () -> KomeliaBook): List<PageMetadata> {
        val pages = bookApi.getBookPages(bookId)
        val version = book().fileVersion(isLocalCopy = bookApi.isContentLocal(bookId))

        return pages.map {
            val width = it.width
            val height = it.height
            PageMetadata(
                bookId = bookId,
                pageNumber = it.number,
                size = if (width != null && height != null) IntSize(width, height) else null,
                fileVersion = version,
            )
        }
    }

    /**
     * fork: the book beyond the one being moved into, with its pages; none when that can't be looked up. The lookup
     * failing (server gone mid-read) used to crash the app as the continuous reader crossed into the next book; now
     * the reader moves on and says the book after can't be found yet.
     */
    private suspend fun siblingOrNone(
        failedNotice: StringResource,
        find: suspend () -> KomeliaBook?,
    ): Pair<KomeliaBook?, List<PageMetadata>> =
        try {
            val book = find()
            book to (if (book != null) pagesBeside(book) else emptyList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "couldn't look up the neighbouring book" }
            appNotifications.add(AppNotification.Normal(getString(failedNotice)))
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

    /** The page shown last of each book read here: newer than what was looked up of the book when it was opened. */
    private val shownLast = MutableStateFlow<Map<KomgaBookId, Int>>(emptyMap())

    /** fork (23 Dec, the user): how the book before or after the open one can be gone on to. */
    data class WayIn(
        /** The page it was left on; null: not begun, or read to its end. */
        val leftOffAt: Int?,
        /** It isn't read as pictures, or its pages couldn't be looked up: it opens by itself, where it was left. */
        val opensAlone: Boolean,
    )

    fun wayInto(book: KomeliaBook, pages: Int = booksState.value?.pagesOf(book.id).orEmpty().size): WayIn {
        val page = shownLast.value[book.id] ?: book.pageReached.takeIf { book.readProgress?.completed == false }
        return WayIn(leftOffAt = page?.takeIf { it > 1 && it < pages }, opensAlone = pages == 0)
    }

    private fun isRead(book: KomeliaBook, pages: Int) =
        shownLast.value[book.id]?.let { it >= pages } ?: (book.readProgress?.completed == true)

    /** The book after this one, on [page]. */
    suspend fun loadNextBook(page: Int = 1) {
        val booksState = requireNotNull(booksState.value)
        if (isPageUnsaved) onProgressChange(readProgressPage.value)
        if (booksState.nextBook != null) {
            if (beforeNextBook?.invoke(booksState.nextBook) == false) return
            if (booksState.nextBookPages.isEmpty()) return openAnew(booksState.nextBook)
            val (nextBook, nextBookPages) = siblingOrNone(Res.string.reader_next_not_found_yet) {
                getNextBook(booksState.nextBook.id)
            }

            // fork (upstream #186): the page first, then the book, as loadPreviousBook does. The other way round, the
            // reader could look for the old book's page in a shorter new book and crash
            // fork (23 Dec): coming to the cover of one that was begun, or read, doesn't change its place: only turning
            // a page in it does, as when it is opened
            val keepsItsPlace = page == 1 &&
                (wayInto(booksState.nextBook).leftOffAt != null ||
                    isRead(booksState.nextBook, booksState.nextBookPages.size))
            readProgressPage.value = page
            this.booksState.value = BookState(
                currentBook = booksState.nextBook,
                currentBookPages = booksState.nextBookPages,
                previousBook = booksState.currentBook,
                previousBookPages = booksState.currentBookPages,

                nextBook = nextBook,
                nextBookPages = nextBookPages
            )
            if (!keepsItsPlace) onProgressChange(page)
        } else if (OpenedFiles.isOne(booksState.currentBook.id)) {
            // fork: a file from another app has no series to show; under the reader is the way back to that app
            navigator.pop()
        } else {
            navigator replace MainScreen(
                if (booksState.currentBook.oneshot) OneshotScreen(booksState.currentBook, bookSiblingsContext)
                else SeriesScreen(booksState.currentBook.seriesId)
            )
        }
    }

    /** The book before this one, on [page]; null: on its last. Its place is kept until a page is turned in it. */
    suspend fun loadPreviousBook(page: Int? = null) {
        val booksState = requireNotNull(booksState.value)
        if (booksState.previousBook != null) {
            if (booksState.previousBookPages.isEmpty()) return openAnew(booksState.previousBook)
            val (previousBook, previousBookPages) = siblingOrNone(Res.string.reader_previous_not_found_yet) {
                getPreviousBook(booksState.previousBook.id)
            }

            isPageUnsaved = false
            readProgressPage.value = page ?: booksState.previousBookPages.size
            this.booksState.value = BookState(
                currentBook = booksState.previousBook,
                currentBookPages = booksState.previousBookPages,
                nextBook = booksState.currentBook,
                nextBookPages = booksState.currentBookPages,

                previousBook = previousBook,
                previousBookPages = previousBookPages,
            )
        } else
            appNotifications.add(AppNotification.Normal(getString(Res.string.reader_at_the_beginning)))
        return
    }

    suspend fun onProgressChange(page: Int) {
        readProgressPage.value = page
        isPageUnsaved = false
        booksState.value?.currentBook?.let { book -> shownLast.update { it + (book.id to page) } }

        val currentBook = booksState.value?.currentBook
        if (markReadProgress && currentBook != null) sendPage(currentBook, page)
    }

    /** fork: the page turned to last in each book, until it is sent. */
    private val pagesToSend = MutableStateFlow<Map<KomgaBookId, Int>>(emptyMap())
    private val sending = Mutex()

    /**
     * fork (24 Dec): one page after the other, and only the newest of those turned to meanwhile. They were sent all at
     * once, and a slow answer to an earlier one left the server on that page. Goes on when the reader is closed.
     */
    private suspend fun sendPage(book: KomeliaBook, page: Int) {
        pagesToSend.update { it + (book.id to page) }
        withContext(NonCancellable) {
            sending.withLock {
                val newest = pagesToSend.getAndUpdate { it - book.id }[book.id] ?: return@withLock
                appNotifications.runCatchingToNotifications {
                    // fork: a book Komga no longer has is said once, not at every page turn
                    bookWatch.unlessGone(book) {
                        bookApi.markReadProgress(book.id, KomgaBookReadProgressUpdateRequest(newest))
                    }
                }
            }
        }
    }

    /** The page on screen came with a replaced file: going on from it to the next book saves it ([loadNextBook]). */
    private var isPageUnsaved = false

    /** How often the file of a book open here was gone and came back. */
    private var timesBack = 0

    /**
     * fork (12 Dec): [change]'s file is another one now: its pages are asked for again, under the new file's version
     * (see [PageId]), and the reader stays on the page it was on, or on the last one of a shorter book. False when
     * the new pages can't be had yet (Komga reads a replaced file first, and tells again when it has).
     */
    private suspend fun onBookFileChanged(change: OpenBookChange): Boolean {
        val book = change.book
        val found = loadBookPages(book)
        if (found.isEmpty()) return false
        // the same file, back again: pages that failed meanwhile are kept as failed, so these count as other ones
        val pages = if (!change.isBack) found
        else (++timesBack).let { times -> found.map { it.copy(fileVersion = "${it.fileVersion}-$times") } }
        val state = booksState.value ?: return false
        if (state.currentBook.id == book.id) {
            isLocalCopy.value = bookApi.isContentLocal(book.id)
            // before the pages: a page the new file doesn't have must not be looked for
            readProgressPage.value = readProgressPage.value.coerceIn(1, pages.size)
        }
        // the page isn't saved here: on the last one of a shorter book that would mark it as read
        if (state.currentBook.id == book.id) isPageUnsaved = true
        booksState.value = state.withPages(book, pages)
        return true
    }

    /** The one picked in this reader, for as long as it is open: also after Panels mode is switched on or off. */
    @Volatile
    private var pickedReadingDirection: PagedReadingDirection? = null

    /** For reading by pages and by panels: the one picked here, else the series' own, else the one last picked. */
    suspend fun pagedReadingDirection(): PagedReadingDirection =
        pickedReadingDirection ?: when (series.value?.metadata?.readingDirection) {
            KomgaReadingDirection.LEFT_TO_RIGHT -> PagedReadingDirection.LEFT_TO_RIGHT
            KomgaReadingDirection.RIGHT_TO_LEFT -> PagedReadingDirection.RIGHT_TO_LEFT
            else -> readerSettingsRepository.getPagedReaderReadingDirection().first()
        }

    fun onPagedReadingDirectionChange(direction: PagedReadingDirection) {
        pickedReadingDirection = direction
        stateScope.launch { readerSettingsRepository.putPagedReaderReadingDirection(direction) }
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

    /**
     * fork: this reader is in front (again). While a file opened from another app is read there are two, and what is
     * kept for the book on screen, such as its colours, is then that one's.
     */
    fun onInFront() {
        booksState.value?.currentBook?.let { currentBookId.value = it.id }
    }

    fun onDispose() {
        booksState.value?.currentBook?.let { currentBookId.compareAndSet(it.id, null) }
        previewLoadScope.cancel()
    }
}

@CommonParcelize
data class PageMetadata(
    val bookId: @CommonParcelizeRawValue KomgaBookId,
    val pageNumber: Int,
    val size: @CommonParcelizeRawValue IntSize?,
    /** fork: which version of the book's file the page is of (see [fileVersion]) */
    val fileVersion: String = "",
) : CommonParcelable {
    fun isLandscape(): Boolean {
        if (size == null) return false
        return size.width > size.height
    }

    fun toPageId() = PageId(bookId.value, pageNumber, fileVersion)
}

data class BookState(
    val currentBook: KomeliaBook,
    val currentBookPages: List<PageMetadata>,
    val previousBook: KomeliaBook?,
    val previousBookPages: List<PageMetadata>,
    val nextBook: KomeliaBook?,
    val nextBookPages: List<PageMetadata>,
) {
    /** fork: the pages of the book read now, or of the one before or after it; none for another book. */
    fun pagesOf(book: KomgaBookId): List<PageMetadata> = when (book) {
        currentBook.id -> currentBookPages
        previousBook?.id -> previousBookPages
        nextBook?.id -> nextBookPages
        else -> emptyList()
    }

    /** fork: [book] with its [pages] in place of what was known of it, wherever it is: read now, before or after. */
    fun withPages(book: KomeliaBook, pages: List<PageMetadata>) = copy(
        currentBook = if (currentBook.id == book.id) book else currentBook,
        currentBookPages = if (currentBook.id == book.id) pages else currentBookPages,
        previousBook = if (previousBook?.id == book.id) book else previousBook,
        previousBookPages = if (previousBook?.id == book.id) pages else previousBookPages,
        nextBook = if (nextBook?.id == book.id) book else nextBook,
        nextBookPages = if (nextBook?.id == book.id) pages else nextBookPages,
    )
}

/**
 * fork: tells versions of the book's file apart, so pages kept from an earlier one aren't shown for the new one. The
 * date is to the second, as the device keeps it: a downloaded copy has the date of the file it was made from, so its
 * pages and the streamed ones are the same version.
 */
fun KomeliaBook.fileVersion(isLocalCopy: Boolean): String {
    val date = localFileLastModified?.takeIf { isLocalCopy } ?: fileLastModified
    return "${date.epochSeconds}-$sizeBytes"
}
