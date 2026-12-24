// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.MutatePriority
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntRect
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.reactivecircus.cache4k.Cache
import io.github.reactivecircus.cache4k.CacheEvent.Evicted
import io.github.reactivecircus.cache4k.CacheEvent.Expired
import io.github.reactivecircus.cache4k.CacheEvent.Removed
import io.ktor.util.collections.ConcurrentMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import snd.komelia.AppNotifications
import snd.komelia.image.BookImageLoader
import snd.komelia.image.ReaderImage
import snd.komelia.image.ReaderImage.PageId
import snd.komelia.image.ReaderImageFactory
import snd.komelia.image.ReaderImageResult
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.ContinuousReadingDirection
import snd.komelia.settings.model.ContinuousReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.ContinuousReadingDirection.RIGHT_TO_LEFT
import snd.komelia.settings.model.ContinuousReadingDirection.TOP_TO_BOTTOM
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.BookState
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaReadingDirection
import kotlin.math.abs
import kotlin.math.roundToInt

private val logger = KotlinLogging.logger("ContinuousReaderState")

class ContinuousReaderState(
    private val cleanupScope: CoroutineScope,
    private val readerState: ReaderState,
    private val imageLoader: BookImageLoader,
    private val settingsRepository: ImageReaderSettingsRepository,
    private val notifications: AppNotifications,
    private val readerImageFactory: ReaderImageFactory,
    private val pageChangeFlow: MutableSharedFlow<Unit>,
    val screenScaleState: ScreenScaleState,
) {
    private val stateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val imageLoadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    val lazyListState = LazyListState(0, 0)

    /**
     * fork (12 Dec): a book's file was replaced and the reader hasn't moved since. Its new pages take their size one
     * by one, so others come and go on screen: that isn't reading, and no page is saved for it.
     */
    private var isFileNew = false

    /** Where on its page the reader is, kept as the pages take another size with the window. */
    private val placeOnPage = PlaceOnPage(lazyListState)

    /** What comes and goes on screen now isn't scrolled to by the reader. */
    val isSettling get() = isFileNew || placeOnPage.isHeld

    /** To be told of each layout of the list, before anything is made of the pages it shows. */
    fun onLayout(layout: LazyListLayoutInfo) = placeOnPage.onLayout(layout)

    private fun onReaderMoves() {
        isFileNew = false
        placeOnPage.release()
    }

    /** Scrolls the list, for [screenScaleState]; from then on it is the reader who moves. */
    private val scrollable = object : ScrollableState by lazyListState {
        override suspend fun scroll(scrollPriority: MutatePriority, block: suspend ScrollScope.() -> Unit) {
            onReaderMoves()
            lazyListState.scroll(scrollPriority, block)
        }
    }

    val readingDirection = MutableStateFlow(TOP_TO_BOTTOM)
    val sidePaddingFraction = MutableStateFlow(.3f)
    val sidePaddingPx = MutableStateFlow(0)
    val pageSpacing = MutableStateFlow(0)
    val imageStretchToFit = readerState.imageStretchToFit.asStateFlow()

    val pageIntervals = MutableStateFlow<List<BookPagesInterval>>(emptyList())
    private val currentIntervalIndex = MutableStateFlow(0)

    val currentBookPages = readerState.booksState.filterNotNull().map { it.currentBookPages }
    val currentBookPageIndex = readerState.readProgressPage.map { it - 1 }

    /** The book that is read, with its pages in the list. */
    private val bookInView = combine(pageIntervals, currentIntervalIndex) { books, index -> books.getOrNull(index) }

    /** Whether the first or the last book in the list is the series' first or last, or its neighbour is looked up. */
    val isAtStart = combine(currentIntervalIndex, readerState.booksState) { index, books ->
        index == 0 && books?.previousBook == null
    }
    val isAtEnd = combine(pageIntervals, currentIntervalIndex, readerState.booksState) { shown, index, books ->
        index == shown.lastIndex && books?.nextBook == null
    }

    private val imageCache = Cache.Builder<PageId, Deferred<ReaderImageResult>>()
        .maximumCacheSize(10)
        .eventListener {
            val (key, value) = when (it) {
                is Evicted -> it.key to it.value
                is Expired -> it.key to it.value
                is Removed -> it.key to it.value
                else -> null
            } ?: return@eventListener

            cleanupScope.launch {
                val image = value.await().image ?: return@launch
                if (!imagesInUse.containsKey(key)) image.close()
            }
        }
        .build()
    private val imagesInUse: MutableMap<PageId, ReaderImage> = ConcurrentMap()
    private val imageDisplayFlow: MutableSharedFlow<ReaderImage> = MutableSharedFlow()

    suspend fun initialize() {
        loadSettings()

        readerState.booksState.filterNotNull()
            .onEach { newState -> onBooksStateChange(newState) }
            .launchIn(stateScope)

        screenScaleState.areaSize
            .filter { it != IntSize.Zero }
            .onEach {
                applyPadding()
                screenScaleState.setZoom(0f)
            }
            .launchIn(stateScope)

        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .combine(screenScaleState.areaSize) { _, _ -> }
            .combine(screenScaleState.targetSize) { _, _ -> }
            .combine(sidePaddingFraction) { _, _ -> }
            .combine(imageStretchToFit) { _, _ -> }
            .combine(screenScaleState.transformation.map { it.scale }.distinctUntilChanged()) { _, _ -> }
            .conflate()
            .onEach {
                updateVisibleImages()
                delay(100)
            }.launchIn(stateScope)

        imageDisplayFlow.drop(1).onEach { pageChangeFlow.emit(Unit) }.launchIn(stateScope)
    }

    /** Reading direction, side padding and page spacing from the settings, and the matching scroll orientation. */
    private suspend fun loadSettings() {
        readingDirection.value = when (readerState.series.value?.metadata?.readingDirection) {
            KomgaReadingDirection.WEBTOON -> TOP_TO_BOTTOM
            else -> settingsRepository.getContinuousReaderReadingDirection().first()
        }
        sidePaddingFraction.value = settingsRepository.getContinuousReaderPadding().first()
        pageSpacing.value = settingsRepository.getContinuousReaderPageSpacing().first().coerceAtMost(99999)

        screenScaleState.setScrollState(scrollable)
        when (readingDirection.value) {
            TOP_TO_BOTTOM -> screenScaleState.setScrollOrientation(Orientation.Vertical, false)
            LEFT_TO_RIGHT -> screenScaleState.setScrollOrientation(Orientation.Horizontal, false)
            RIGHT_TO_LEFT -> screenScaleState.setScrollOrientation(Orientation.Horizontal, true)
        }
    }

    // fork: initialize's three cases as their own functions (was one long block; same steps)
    private suspend fun onBooksStateChange(newState: BookState) {
        val currentIntervals = pageIntervals.value
        val currentBook = currentIntervals.getOrNull(currentIntervalIndex.value)?.book
        val movedToPreviousBook = currentBook?.id == newState.nextBook?.id

        when {
            currentIntervals.isEmpty() -> showFirstBooks(newState)
            currentBook?.id == newState.currentBook.id -> onBookFileChanged(newState, currentIntervals)
            movedToPreviousBook -> onMovedToPreviousBook(newState, currentIntervals)
            else -> onMovedToNextBook(newState, currentIntervals)
        }
    }

    /** The reader opened: the previous, current and next books, scrolled to the current book's read progress. */
    private suspend fun showFirstBooks(newState: BookState) {
        pageIntervals.value = listOfNotNull(
            newState.previousBook?.let { BookPagesInterval(it, newState.previousBookPages) },
            BookPagesInterval(newState.currentBook, newState.currentBookPages),
            newState.nextBook?.let { BookPagesInterval(it, newState.nextBookPages) }
        )

        if (newState.previousBook == null) {
            currentIntervalIndex.value = 0
        } else {
            currentIntervalIndex.value = 1
        }
        lazyListState.scrollToItem(itemOf(currentIntervalIndex.value, readerState.readProgressPage.value))
    }

    /** Where in the list a page of the book at [interval] is: there is a card before each book, the first one too. */
    private fun itemOf(interval: Int, pageNumber: Int) =
        pageIntervals.value.take(interval).sumOf { it.pages.size + 1 } + pageNumber

    /**
     * fork (12 Dec): still the same book: the file of one of the books changed (see OpenBookWatch), so its pages are
     * put in the place of the old ones. The page read stays on screen; in a shorter book, its last one.
     */
    private suspend fun onBookFileChanged(newState: BookState, currentIntervals: List<BookPagesInterval>) {
        val pages = buildMap {
            put(newState.currentBook.id, newState.currentBook to newState.currentBookPages)
            newState.previousBook?.let { put(it.id, it to newState.previousBookPages) }
            newState.nextBook?.let { put(it.id, it to newState.nextBookPages) }
        }
        val readNow = currentIntervalIndex.value
        val updated = currentIntervals.mapIndexed { index, interval ->
            val (book, newPages) = pages[interval.book.id] ?: return@mapIndexed interval
            val sameFile = interval.pages.firstOrNull()?.fileVersion == newPages.firstOrNull()?.fileVersion
            when {
                sameFile -> interval
                // no more than can be put before the page on screen without losing its place (see below)
                index < readNow -> BookPagesInterval(book, newPages.takeLast(100))
                else -> BookPagesInterval(book, newPages)
            }
        }
        if (updated != currentIntervals) {
            placeOnPage.release()
            isFileNew = true
        }
        pageIntervals.value = updated
        if (updated[readNow] == currentIntervals[readNow]) return
        lazyListState.requestScrollToItem(itemOf(readNow, readerState.readProgressPage.value))
    }

    /** Scrolled back into the previous book: its own previous book is put in front, if not there yet. */
    private suspend fun onMovedToPreviousBook(newState: BookState, currentIntervals: List<BookPagesInterval>) {
        val isNew = newState.previousBook != null &&
            currentIntervals.none { it.book.id == newState.previousBook.id }

        // on new interval prepend interval index stays the same because old previous interval becomes
        // current one
        // int4 -> int5 -> int6
        //          ^current
        // becomes
        //  int3 -> int4 -> int5 -> int6
        //           ^current
        if (isNew) {
            withContext(Dispatchers.Default) {
                pageIntervals.value = listOf(
                    BookPagesInterval(
                        newState.previousBook,
                        // https://issuetracker.google.com/issues/273025639
                        // can only prepend 130 elements without losing current items position
                        newState.previousBookPages.takeLast(100)
                    )
                ).plus(currentIntervals)
            }
        }
        // decrement interval index if previous interval already exists
        // int4 -> int5 -> int6 -> int7
        //                  ^current
        // becomes
        // int4 -> int5 -> int6 -> int7
        //          ^current
        else {
            currentIntervalIndex.update { it - 1 }
        }
    }

    /** Scrolled on into the next book: its own next book is added at the end, if not there yet. */
    private suspend fun onMovedToNextBook(newState: BookState, currentIntervals: List<BookPagesInterval>) {
        val isNew = newState.nextBook != null &&
            currentIntervals.none { it.book.id == newState.nextBook.id }

        if (isNew) {
            withContext(Dispatchers.Default) {
                pageIntervals.value = currentIntervals.plus(
                    BookPagesInterval(
                        newState.nextBook,
                        newState.nextBookPages
                    )
                )
            }
        }
        currentIntervalIndex.update { it + 1 }
    }

    fun stop() {
        stateScope.coroutineContext.cancelChildren()
        imageLoadScope.coroutineContext.cancelChildren()
        pageIntervals.value = emptyList()
        currentIntervalIndex.value = 0
        placeOnPage.release()

        imagesInUse.values.forEach { it.close() }
        imagesInUse.clear()
        imageCache.invalidateAll()
    }

    suspend fun onCurrentPageChange(page: PageMetadata) {
        val isInOtherBook = page.bookId != readerState.booksState.value?.currentBook?.id
        if (isInOtherBook && !goToBook(page.bookId, page.pageNumber)) return
        checkAndLoadMissingIntervalPagesAt(page)
        // the page come to with its book is saved by then, or not on purpose: a begun book's place is kept until
        // another page of it is reached, as in the paged reader
        if (readerState.readProgressPage.value != page.pageNumber) readerState.onProgressChange(page.pageNumber)
    }

    /**
     * fork (23 Dec): makes [book] the one that is read, on [page], by way of the books between when it isn't the one
     * before or after (very short ones can be scrolled past at once). False when the reader stays where it is: the
     * user would rather have the next book's newer version, or it opens by itself.
     */
    private suspend fun goToBook(book: KomgaBookId, page: Int): Boolean {
        while (true) {
            val current = readerState.booksState.value?.currentBook?.id
            if (current == book) return true
            val books = pageIntervals.value.map { it.book.id }
            val from = books.indexOf(current)
            val to = books.indexOf(book)
            if (from < 0 || to < 0) return false
            if (to > from) readerState.loadNextBook(if (to == from + 1) page else 1)
            else readerState.loadPreviousBook(if (to == from - 1) page else null)

            val now = readerState.booksState.value?.currentBook?.id
            if (now == current) return false
            bookInView.first { it?.book?.id == now }
        }
    }

    /**
     * fork (23 Dec, the user): from the card before or after a book: that other book, on [page]. That isn't saved as
     * its place, as in the paged reader: only its next page is. The book can be the open one already, by a page of it
     * above or below the card.
     */
    fun openBook(book: KomeliaBook, page: Int) {
        stateScope.launch {
            if (!goToBook(book.id, page)) return@launch
            readerState.readProgressPage.value = page
            scrollToBookPage(page)
        }
    }

    fun wayInto(book: BookPagesInterval) =
        readerState.wayInto(book.book, pages = book.pages.lastOrNull()?.pageNumber ?: 0)

    /** Whether the book at [interval] is still to come, seen from the one that is read. */
    fun isAhead(interval: Int) = interval > currentIntervalIndex.value

    private suspend fun checkAndLoadMissingIntervalPagesAt(page: PageMetadata) {
        val currentIntervalIndex = currentIntervalIndex.value
        val currentInterval = pageIntervals.value[currentIntervalIndex]

        // only check for backwards scrolling and page prepending
        if (currentInterval.pages.first().pageNumber == 1) return

        val fullBookPages = currentBookPages.first()
        if (currentInterval.pages.size == fullBookPages.size) return

        val missingPagesSize = fullBookPages.size - currentInterval.pages.size

        if (page.pageNumber == missingPagesSize + 1) {
            withContext(Dispatchers.Default) {
                val updatedPages = fullBookPages.subList(
                    (missingPagesSize - 100).coerceAtLeast(0),
                    missingPagesSize
                ).plus(currentInterval.pages)
                val updatedInterval = currentInterval.copy(pages = updatedPages)

                pageIntervals.update { current ->
                    current.toMutableList().apply { set(currentIntervalIndex, updatedInterval) }
                }
            }
        }
    }

    suspend fun scrollToLastPage() {
        scrollToBookPage(currentBookPages.first().size)
    }

    suspend fun scrollToBookPage(pageNumber: Int) {
        onReaderMoves()
        val currentIntervalIndex = currentIntervalIndex.value
        val currentInterval = pageIntervals.value[currentIntervalIndex]

        val fullBookPages = currentBookPages.first()
        val hasMissingPages = currentInterval.pages.size != fullBookPages.size
        if (hasMissingPages) {
            withContext(Dispatchers.Default) {
                val updatedInterval = currentInterval.copy(pages = fullBookPages)
                pageIntervals.update { current ->
                    current.toMutableList().apply { set(currentIntervalIndex, updatedInterval) }
                }
            }
        }

        val item = itemOf(currentIntervalIndex, pageNumber)
        if (hasMissingPages) lazyListState.requestScrollToItem(item) else lazyListState.scrollToItem(item)
    }

    /** On by a screen, or until the card between two books is on it as a whole, when a part of it is cut off now. */
    suspend fun scrollScreenForward() {
        val layout = lazyListState.layoutInfo
        val restOfCard = cardsOnScreen().maxOfOrNull { it.offset + it.size - layout.viewportEndOffset } ?: 0
        animateScrollBy(if (restOfCard > 0) minOf(restOfCard, screenLength()).toFloat() else screenLength().toFloat())
    }

    /** As [scrollScreenForward], the other way. */
    suspend fun scrollScreenBackward() {
        val layout = lazyListState.layoutInfo
        val restOfCard = cardsOnScreen().maxOfOrNull { layout.viewportStartOffset - it.offset } ?: 0
        animateScrollBy(-(if (restOfCard > 0) minOf(restOfCard, screenLength()) else screenLength()).toFloat())
    }

    private fun screenLength(): Int = screenScaleState.areaSize.value.let { area ->
        if (readingDirection.value == TOP_TO_BOTTOM) area.height else area.width
    }

    private fun cardsOnScreen() = lazyListState.layoutInfo.visibleItemsInfo.filter { it.key !is PageMetadata }

    private suspend fun animateScrollBy(amount: Float) {
        onReaderMoves()
        when {
            amount > 0 && lazyListState.canScrollForward -> {
                lazyListState.animateScrollBy(amount, spring(stiffness = Spring.StiffnessLow))
            }

            amount < 0 && lazyListState.canScrollBackward -> {
                lazyListState.animateScrollBy(amount, spring(stiffness = Spring.StiffnessLow))
            }

            // fork: the sign was the wrong way round: forward at the very end went back
            else -> scrollBy(panFor(readingDirection.value, amount))
        }
    }

    fun scrollBy(amount: Float) {
        when (readingDirection.value) {
            TOP_TO_BOTTOM -> {
                screenScaleState.addPan(Offset(0f, amount))
            }

            LEFT_TO_RIGHT -> {
                screenScaleState.addPan(Offset(amount, 0f))
            }

            RIGHT_TO_LEFT -> {
                screenScaleState.addPan(Offset(amount, 0f))
            }
        }
    }

    private fun getPagesFor(bookId: KomgaBookId): List<PageMetadata>? {
        val intervals = pageIntervals.value
        val currentIntervalIndex = currentIntervalIndex.value

        val currentInterval = intervals[currentIntervalIndex]
        val nextInterval = intervals.getOrNull(currentIntervalIndex + 1)
        val previousInterval = intervals.getOrNull(currentIntervalIndex - 1)

        return when (bookId) {
            currentInterval.book.id -> currentInterval.pages
            nextInterval?.book?.id -> nextInterval.pages
            previousInterval?.book?.id -> previousInterval.pages

            else -> intervals.firstOrNull { it.book.id == bookId }?.pages
        }
    }

    /** fork: Try again on a failed page: forget its cached result (a failure is cached too) and load it again. */
    suspend fun retryImage(page: PageMetadata): ReaderImageResult {
        imageCache.invalidate(page.toPageId())
        return getImage(page)
    }

    suspend fun getImage(requestPage: PageMetadata): ReaderImageResult {
        val requestedPageJob = launchImageJob(requestPage)

        val nextPage = getPagesFor(requestPage.bookId)?.getOrNull(requestPage.pageNumber)
        if (nextPage != null) {
            if (!imagesInUse.containsKey(nextPage.toPageId())) {
                imageLoadScope.launch {
                    val result = launchImageJob(nextPage).await()
                    result.image?.let {
                        val size = getImageDisplaySize(it)
                        it.requestUpdate(
                            maxDisplaySize = size.maxSize,
                            zoomFactor = screenScaleState.transformation.value.scale,
                            visibleDisplaySize = screenScaleState.areaSize.value.toIntRect(),
                        )
                    }

                }
            }
        }

        // fork: and the pages after it fetched, not drawn yet (see ReaderState.fetchAhead)
        val pages = getPagesFor(requestPage.bookId).orEmpty()
        for (further in 1 until readerState.fetchAhead()) {
            pages.getOrNull(requestPage.pageNumber + further)?.let { launchImageJob(it) }
        }

        return requestedPageJob.await()
    }

    private fun launchImageJob(requestPage: PageMetadata): Deferred<ReaderImageResult> {
        val pageId = requestPage.toPageId()
        val cached = imageCache.get(pageId)

        val job = if (cached != null && !cached.isCancelled) cached
        else imageLoadScope.async {
            imageLoader.loadReaderImage(requestPage.bookId, requestPage.pageNumber, requestPage.fileVersion)
        }.also { imageCache.put(pageId, it) }


        return job
    }

    private suspend fun updateVisibleImages() {
        val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
        val visiblePages = visibleItems.mapNotNull { it.key as? PageMetadata }
        // fork: no page on screen (only a "previous/next book" card in a short window): nothing to update;
        // values.first() threw here and stopped the reader
        if (visiblePages.isEmpty()) return
        val visibleImages = visiblePages.map { page -> imagesInUse[page.toPageId()] }
        val scale = screenScaleState.transformation.value.scale

        val firstImage = visibleImages.first()
        if (firstImage != null) {
            val size = getImageDisplaySize(firstImage)
            // only a page cut by the screen's start edge has its visible part worked out
            val visibleArea =
                if (visibleItems.first().key is PageMetadata) firstImageVisibleArea(size)
                else size.displaySize.toIntRect()
            firstImage.requestUpdate(
                visibleDisplaySize = visibleArea,
                zoomFactor = scale,
                maxDisplaySize = size.maxSize
            )
        }
        if (visibleImages.size == 1) return

        // pages between the first and last are shown whole
        visibleImages.drop(1).dropLast(1).filterNotNull().forEach { image ->
            val size = getImageDisplaySize(image)
            image.requestUpdate(
                maxDisplaySize = size.maxSize,
                zoomFactor = scale,
                visibleDisplaySize = size.displaySize.toIntRect(),
            )
        }

        val lastImage = visibleImages.last() ?: return
        val lastImageSize = getImageDisplaySize(lastImage)
        lastImage.requestUpdate(
            // fork (23 Dec): from where the page itself is; the last thing on screen can be the card after it
            visibleDisplaySize = lastImageVisibleArea(
                lastImageSize, visibleItems.last { it.key is PageMetadata }.offset
            ),
            zoomFactor = scale,
            maxDisplaySize = lastImageSize.maxSize
        )
    }

    /** The part of the first page on screen: from the scroll offset into it to its end. */
    private fun firstImageVisibleArea(size: ImageDisplaySize): IntRect {
        val offset = lazyListState.firstVisibleItemScrollOffset
        val width = size.displaySize.width
        val height = size.displaySize.height
        return when (readingDirection.value) {
            TOP_TO_BOTTOM -> IntRect(left = 0, top = offset, right = width, bottom = height)
            LEFT_TO_RIGHT, RIGHT_TO_LEFT -> IntRect(left = offset, top = 0, right = width, bottom = height)
        }
    }

    /** The part of the last page on screen: from its start to the screen's end edge. */
    private fun lastImageVisibleArea(size: ImageDisplaySize, itemOffset: Int): IntRect {
        val containerSize = screenScaleState.areaSize.value
        return when (readingDirection.value) {
            TOP_TO_BOTTOM -> IntRect(
                left = 0,
                top = 0,
                right = size.displaySize.width,
                bottom = (containerSize.height - itemOffset).coerceAtMost(size.displaySize.height)
            )

            LEFT_TO_RIGHT, RIGHT_TO_LEFT -> IntRect(
                left = 0,
                top = 0,
                right = (containerSize.width - itemOffset).coerceAtMost(size.displaySize.width),
                bottom = containerSize.height
            )
        }
    }

    data class ImageDisplaySize(
        val displaySize: IntSize,
        val maxSize: IntSize,
    )

    private suspend fun getImageDisplaySize(image: ReaderImage): ImageDisplaySize {
        val containerSize = screenScaleState.areaSize.value
        return when (readingDirection.value) {
            TOP_TO_BOTTOM -> {
                val width = containerSize.width - (sidePaddingPx.value * 2)
                val maxSize = IntSize(width, Int.MAX_VALUE)
                ImageDisplaySize(
                    displaySize = image.calculateSizeForArea(maxSize, readerState.imageStretchToFit.value) ?: maxSize,
                    maxSize = maxSize
                )
            }

            else -> {
                val height = containerSize.height - (sidePaddingPx.value * 2)
                val maxSize = IntSize(Int.MAX_VALUE, height)
                ImageDisplaySize(
                    displaySize = image.calculateSizeForArea(maxSize, readerState.imageStretchToFit.value) ?: maxSize,
                    maxSize = maxSize
                )
            }
        }
    }

    suspend fun waitForImage(page: PageMetadata): ReaderImage? {
        val cached = imageCache.get(page.toPageId())
        return if (cached != null) {
            when (val result = cached.await()) {
                is ReaderImageResult.Success -> result.image
                is ReaderImageResult.Error -> null
            }
        } else {
            val pageId = page.toPageId()
            val image = imageDisplayFlow.first { it.pageId == pageId }
            image
        }
    }

    suspend fun getPageDisplaySize(page: PageMetadata): Flow<IntSize> {
        return waitForImage(page)?.displaySize?.filterNotNull() ?: flowOf(guessPageDisplaySize(page))
    }

    fun guessPageDisplaySize(page: PageMetadata): IntSize {
        val containerSize = screenScaleState.areaSize.value
        val vertical = readingDirection.value == TOP_TO_BOTTOM
        val pageSize = loadedImageSize(page) ?: page.size ?: nearestPageSize(page)
            ?: return if (vertical) IntSize(containerSize.width, containerSize.height / 2)
            else IntSize(containerSize.width / 2, containerSize.height)

        // pages fit the screen's width (top to bottom) or height (sideways), less the side padding
        val screen = (if (vertical) containerSize.width else containerSize.height) - (sidePaddingPx.value * 2)
        // not stretched: never bigger than the page itself
        val fitTo = if (readerState.imageStretchToFit.value) screen
        else screen.coerceAtMost(if (vertical) pageSize.width else pageSize.height)
        // as big as the page needs along the scroll direction
        return contentSizeForArea(
            contentSize = pageSize,
            maxPageSize = if (vertical) IntSize(fitTo, Int.MAX_VALUE) else IntSize(Int.MAX_VALUE, fitTo),
        )
    }

    /** The page's real size, when its image is already loaded. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadedImageSize(page: PageMetadata): IntSize? {
        val cached = imageCache.get(page.toPageId()) ?: return null
        // fork (24 Dec): given up or failed also counts as completed, and has no picture to give
        if (!cached.isCompleted || cached.getCompletionExceptionOrNull() != null) return null
        return cached.getCompleted().image?.originalSize?.value
    }

    /**
     * The size of the known page nearest to [page], for a guess while [page]'s own is unknown: of the same book, or
     * of the books beside it. fork (23 Dec): only the two pages next to it were asked, so going back into another
     * book its pages began half a screen high, and grew after they had been scrolled past: a tap back went too far.
     */
    private fun nearestPageSize(page: PageMetadata): IntSize? {
        val books = pageIntervals.value
        val sameBook = books.firstOrNull { it.book.id == page.bookId }?.pages.orEmpty()
        return sameBook.filter { it.size != null }.minByOrNull { abs(it.pageNumber - page.pageNumber) }?.size
            ?: books.firstNotNullOfOrNull { book -> book.pages.firstNotNullOfOrNull { it.size } }
    }

    private fun updatePageSize(page: PageMetadata, imageSize: IntSize) {
        val updated = page.copy(size = imageSize)

        pageIntervals.update { current ->
            val intervals = pageIntervals.value
            val currentIntervalIndex = currentIntervalIndex.value

            val intervalIndex = when (updated.bookId) {
                intervals[currentIntervalIndex].book.id -> currentIntervalIndex
                intervals.getOrNull(currentIntervalIndex + 1)?.book?.id -> currentIntervalIndex + 1
                intervals.getOrNull(currentIntervalIndex - 1)?.book?.id -> currentIntervalIndex - 1

                else -> intervals.indexOfFirst { it.book.id == updated.bookId }
            }
            if (intervalIndex == -1) return@update current

            val interval = current[intervalIndex]
            val updatedPages = interval.pages.toMutableList()
            updatedPages[updated.pageNumber - 1] = updated

            val updatedIntervals = current.toMutableList()
            updatedIntervals[intervalIndex] = interval.copy(pages = updatedPages)

            updatedIntervals
        }
    }

    fun onReadingDirectionChange(direction: ContinuousReadingDirection) {
        this.readingDirection.value = direction
        when (direction) {
            TOP_TO_BOTTOM -> screenScaleState.setScrollOrientation(Orientation.Vertical, false)
            LEFT_TO_RIGHT -> screenScaleState.setScrollOrientation(Orientation.Horizontal, false)
            RIGHT_TO_LEFT -> screenScaleState.setScrollOrientation(Orientation.Horizontal, true)
        }

        applyPadding()
        stateScope.launch { settingsRepository.putContinuousReaderReadingDirection(direction) }
    }

    fun onSidePaddingChange(fraction: Float) {
        this.sidePaddingFraction.value = fraction
        applyPadding()
        screenScaleState.setZoom(0f)
        stateScope.launch { settingsRepository.putContinuousReaderPadding(fraction) }
    }

    fun onPageSpacingChange(distance: Int) {
        val newDistance = distance.coerceAtMost(99999)
        this.pageSpacing.value = newDistance
        stateScope.launch { settingsRepository.putContinuousReaderPageSpacing(newDistance) }
    }

    fun onPageDisplay(page: PageMetadata, image: ReaderImage) {
        stateScope.launch {
            imagesInUse[page.toPageId()] = image
            updateVisibleImages()
            imageDisplayFlow.emit(image)
            // fork: waited for. A picture that was only just opened has no size yet, and pages not seen so far take
            // theirs from the ones that are known
            if (page.size == null) updatePageSize(page, image.originalSize.filterNotNull().first())
        }
    }

    fun onPageDispose(page: PageMetadata) {
        val cacheKey = page.toPageId()
        val image = imagesInUse.remove(cacheKey)
        if (image != null && imageCache.get(cacheKey) == null) {
            image.close()
        }
    }

    private fun applyPadding() {
        val contentSize = screenScaleState.areaSize.value
        val (padding, targetSize) = when (readingDirection.value) {
            TOP_TO_BOTTOM -> {
                val padding = (contentSize.width * sidePaddingFraction.value).roundToInt()
                val size = Size(
                    width = contentSize.width.toFloat() - padding * 2,
                    height = contentSize.height.toFloat()
                )
                padding to size
            }

            else -> {
                val padding = (contentSize.height * sidePaddingFraction.value).roundToInt()
                val size = Size(
                    width = contentSize.width.toFloat(),
                    height = contentSize.height.toFloat() - padding * 2
                )
                padding to size
            }
        }

        sidePaddingPx.value = padding
        screenScaleState.setTargetSize(targetSize)
    }

    private fun contentSizeForArea(contentSize: IntSize, maxPageSize: IntSize): IntSize {
        val bestRatio = (maxPageSize.width.toDouble() / contentSize.width)
            .coerceAtMost(maxPageSize.height.toDouble() / contentSize.height)

        val scaledSize = IntSize(
            width = (contentSize.width * bestRatio).roundToInt(),
            height = (contentSize.height * bestRatio).roundToInt()
        )

        return scaledSize
    }

    data class BookPagesInterval(
        val book: KomeliaBook,
        val pages: List<PageMetadata>
    )
}

/** Scrolling on by [amount] as a pan: the pages move against it, except from right to left. */
internal fun panFor(direction: ContinuousReadingDirection, amount: Float): Float =
    if (direction == RIGHT_TO_LEFT) amount else -amount
