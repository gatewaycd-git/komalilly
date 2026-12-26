// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.paged

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import io.github.reactivecircus.cache4k.Cache
import io.github.reactivecircus.cache4k.CacheEvent.Evicted
import io.github.reactivecircus.cache4k.CacheEvent.Expired
import io.github.reactivecircus.cache4k.CacheEvent.Removed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.AppNotifications
import snd.komelia.image.BookImageLoader
import snd.komelia.image.ReaderImage.PageId
import snd.komelia.image.ReaderImageResult
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.settings.ImageReaderSettingsRepository
import snd.komelia.settings.model.LayoutScaleType
import snd.komelia.settings.model.PageDisplayLayout
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES
import snd.komelia.settings.model.PageDisplayLayout.DOUBLE_PAGES_NO_COVER
import snd.komelia.settings.model.PageDisplayLayout.SINGLE_PAGE
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.PagedReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.PagedReadingDirection.RIGHT_TO_LEFT
import snd.komelia.ui.reader.image.BookState
import snd.komelia.ui.reader.image.PageMetadata
import snd.komelia.ui.reader.image.ReaderState
import snd.komelia.ui.reader.image.ScreenScaleState
import snd.komelia.ui.reader.image.common.LOADING_PAGE_RATIO
import snd.komelia.ui.reader.image.SpreadIndex
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookEnd
import snd.komelia.ui.reader.image.paged.PagedReaderState.TransitionPage.BookStart
import snd.komga.client.common.KomgaReadingDirection
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private val DRAW_WAIT = 5.seconds

private val logger =
    io.github.oshai.kotlinlogging.KotlinLogging.logger("snd.komelia.ui.reader.image.paged.PagedReaderState")

class PagedReaderState(
    private val cleanupScope: CoroutineScope,
    private val settingsRepository: ImageReaderSettingsRepository,
    private val appNotifications: AppNotifications,
    private val readerState: ReaderState,
    private val imageLoader: BookImageLoader,
    private val pageChangeFlow: MutableSharedFlow<Unit>,
    val screenScaleState: ScreenScaleState,
) {
    private val stateScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pageLoadScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // fork (10 Dec): the pages' downloads, apart from the work of showing a spread ([pageLoadScope]): a page turn ends
    // that work but not a download still wanted (see [loadPage])
    private val pageFetchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // room for 1 spread behind and up to 4 ahead with double pages (see ReaderState.preloadAhead)
    private val imageCache = Cache.Builder<PageId, Deferred<Page>>()
        .maximumCacheSize(14)
        .eventListener {
            val value = when (it) {
                is Evicted -> it.value
                is Expired -> it.value
                is Removed -> it.value
                else -> null
            } ?: return@eventListener

            cleanupScope.launch { value.await().imageResult?.image?.close() }
        }
        .build()

    val pageSpreads = MutableStateFlow<List<List<PageMetadata>>>(emptyList())

    /** fork: the pages the reader was last set up with; null: none yet (see [onNewBookLoaded]) */
    private var shownPages: List<PageMetadata>? = null
    val currentSpreadIndex = MutableStateFlow(0)
    val currentSpread: MutableStateFlow<PageSpread> = MutableStateFlow(PageSpread(emptyList()))
    val transitionPage: MutableStateFlow<TransitionPage?> = MutableStateFlow(null)

    val layout = MutableStateFlow(SINGLE_PAGE)
    val layoutOffset = MutableStateFlow(false)
    val scaleType = MutableStateFlow(LayoutScaleType.SCREEN)
    val readingDirection = MutableStateFlow(LEFT_TO_RIGHT)

    suspend fun initialize() {
        layout.value = settingsRepository.getPagedReaderDisplayLayout().first()
        scaleType.value = settingsRepository.getPagedReaderScaleType().first()
        readingDirection.value = when (readerState.series.value?.metadata?.readingDirection) {
            KomgaReadingDirection.LEFT_TO_RIGHT -> LEFT_TO_RIGHT
            KomgaReadingDirection.RIGHT_TO_LEFT -> RIGHT_TO_LEFT
            else -> settingsRepository.getPagedReaderReadingDirection().first()
        }

        screenScaleState.setScrollState(null)
        screenScaleState.setScrollOrientation(Orientation.Vertical, false)


        combine(screenScaleState.areaSize, readerState.imageStretchToFit) {}
            .drop(1)
            .conflate()
            .onEach {
                loadShownAgain()
            }.launchIn(stateScope)

        screenScaleState.transformation.drop(1).conflate()
            .onEach {
                val spread = currentSpread.value
                updateSpreadImageState(
                    spread = spread,
                    screenScaleState = screenScaleState,
                    readingDirection = readingDirection.value,
                )
                val containerSize = screenScaleState.areaSize.value
                val maxPageSize = getMaxPageSize(spread.pages.map { it.metadata }, containerSize)
                val targetSize = fitToScreenZoom(spread.pages, maxPageSize, spread.layout)
                screenScaleState.setTargetSize(targetSize.toSize())
            }
            .launchIn(stateScope)

        readerState.booksState
            .filterNotNull()
            .onEach { newBook -> onNewBookLoaded(newBook) }
            .launchIn(stateScope)
    }

    fun stop() {
        shownPages = null
        stateScope.coroutineContext.cancelChildren()
        // fork: the pages still being loaded too
        pageLoadScope.coroutineContext.cancelChildren()
        pageFetchScope.coroutineContext.cancelChildren()
        imageCache.invalidateAll()
    }

    private suspend fun updateSpreadImageState(
        spread: PageSpread,
        screenScaleState: ScreenScaleState,
        readingDirection: PagedReadingDirection,
    ) {
        val maxPageSize = getMaxPageSize(spread.pages.map { it.metadata }, screenScaleState.areaSize.value)
        val zoomFactor = screenScaleState.transformation.value.scale
        val offset = screenScaleState.transformation.value.offset
        val areaSize = screenScaleState.areaSize.value.toSize()
        val stretchToFit = readerState.imageStretchToFit.value


        val pages = spread.pages
        var xOffset = offset.x
        pages.forEachIndexed { index, result ->
            if (result.imageResult is ReaderImageResult.Success) {
                val image = result.imageResult.image
                val imageDisplaySize = image.calculateSizeForArea(maxPageSize, stretchToFit) ?: maxPageSize

                val imageHorizontalVisibleWidth =
                    (imageDisplaySize.width * zoomFactor - areaSize.width) / 2

                // fork (23 Dec): a page alone lies on one side too, it was taken to be in the middle
                val side = sideOf(index, pages.map { it.metadata }, layout.value, readingDirection)
                val imageHorizontalDisplayOffset = offset.x + side * (imageDisplaySize.width / 2 * zoomFactor)

                val top =
                    ((((imageDisplaySize.height * zoomFactor - areaSize.height) / 2) - offset.y) / zoomFactor)
                        .roundToInt()
                        .coerceIn(0..imageDisplaySize.height)

                val left =
                    ((imageHorizontalVisibleWidth - imageHorizontalDisplayOffset) / zoomFactor)
                        .roundToInt()
                        .coerceIn(0..imageDisplaySize.width)

                val visibleArea = IntRect(
                    top = top,
                    left = left,
                    bottom = (top + areaSize.height / zoomFactor)
                        .roundToInt()
                        .coerceAtMost(imageDisplaySize.height),
                    right = (left + (areaSize.width) / zoomFactor)
                        .roundToInt()
                        .coerceAtMost(imageDisplaySize.width),
                )

                image.requestUpdate(
                    visibleDisplaySize = visibleArea,
                    zoomFactor = zoomFactor,
                    maxDisplaySize = maxPageSize
                )
                xOffset += maxPageSize.width

            }
        }
    }

    private fun onNewBookLoaded(bookState: BookState) {
        // fork (12 Dec): only the book before or after this one changed (its file was replaced): this one stays put
        if (bookState.currentBookPages == shownPages && currentSpread.value.pages.isNotEmpty()) return
        shownPages = bookState.currentBookPages
        transitionPage.value = null
        val pageSpreads = pairPages(bookState.currentBookPages, layout.value, layoutOffset.value)
        this.pageSpreads.value = pageSpreads

        if (pageSpreads.isEmpty()) return
        // fork (upstream #186): a page the new book doesn't have (it's shorter) opens its first page, not a crash
        val newSpreadIndex = pageSpreads.indexOfFirst { spread ->
            spread.any { it.pageNumber == readerState.readProgressPage.value }
        }.coerceAtLeast(0)

        currentSpread.value = PageSpread(
            pages = pageSpreads[newSpreadIndex].map { Page(it, null) },
            layout = layout.value,
        )
        currentSpreadIndex.value = newSpreadIndex

        loadPage(newSpreadIndex)
    }

    fun nextPage() {
        if (goOnByOne(forward = true)) return
        val currentSpreadIndex = currentSpreadIndex.value
        val currentTransitionPage = transitionPage.value
        when {
            currentSpreadIndex < pageSpreads.value.size - 1 -> {
                if (currentTransitionPage != null) this.transitionPage.value = null
                else onPageChange(currentSpreadIndex + 1)
            }

            currentTransitionPage == null -> {
                val bookState = readerState.booksState.value ?: return
                this.transitionPage.value = BookEnd(
                    currentBook = bookState.currentBook,
                    nextBook = bookState.nextBook
                )
            }

            // fork (23 Dec): a book of one page: back to it from "previous book"
            currentTransitionPage is BookStart -> this.transitionPage.value = null

            currentTransitionPage is BookEnd && currentTransitionPage.nextBook != null -> goToBook { loadNextBook() }
        }
    }

    fun previousPage() {
        if (goOnByOne(forward = false)) return
        val currentSpreadIndex = currentSpreadIndex.value
        val currentTransitionPage = transitionPage.value
        when {
            currentSpreadIndex != 0 -> {
                if (currentTransitionPage != null) this.transitionPage.value = null
                else onPageChange(currentSpreadIndex - 1)

            }

            currentTransitionPage == null -> {
                val bookState = readerState.booksState.value ?: return
                this.transitionPage.value = BookStart(
                    currentBook = bookState.currentBook,
                    previousBook = bookState.previousBook
                )
            }

            // fork (23 Dec): a book of one page: back to it from its end
            currentTransitionPage is BookEnd -> this.transitionPage.value = null

            currentTransitionPage is BookStart && currentTransitionPage.previousBook != null ->
                goToBook { loadPreviousBook() }
        }
    }

    private fun goToBook(load: suspend ReaderState.() -> Unit) {
        stateScope.launch {
            currentSpread.value = PageSpread(emptyList())
            transitionPage.value = null
            readerState.load()
        }
    }

    /** fork (23 Dec, the user): from the card before or after a book: that other book, on [page]. */
    fun openOtherBook(page: Int) {
        val card = transitionPage.value
        if (card?.otherBook == null) return
        goToBook { if (card is BookEnd) loadNextBook(page) else loadPreviousBook(page) }
    }

    fun wayInto(book: KomeliaBook) = readerState.wayInto(book)

    /** fork (23 Dec): what the reader's window shows, and how: pages, or the card before or after a book. */
    data class InView(
        val spread: PageSpread,
        val card: TransitionPage?,
        val at: ScreenScaleState.Transformation,
        /** Of the window's width; a card counts as all of it. */
        val width: Float,
        /** Of two pages the one that is in view now as well: how wide it is. */
        val staying: Float = 0f,
    ) {
        /** The same for as long as it is the same pages, moved, zoomed or still being loaded. */
        val key: Any get() = card ?: spread.pages.map { it.metadata }
    }

    fun inView() = InView(
        spread = currentSpread.value,
        card = transitionPage.value,
        at = screenScaleState.transformation.value,
        width = screenScaleState.widthInView(),
    )

    /** fork (23 Dec): whether there is something [nextPage] (or [previousPage]) goes to. */
    fun canTurn(forward: Boolean): Boolean = when (val card = transitionPage.value) {
        null -> true
        is BookEnd -> !forward || card.nextBook != null
        is BookStart -> forward || card.previousBook != null
    }

    /**
     * fork (23 Dec): what [nextPage] (or [previousPage]) would show, for the swipe that pulls it in: as it is so far, a
     * page not loaded yet says so. Null: that isn't known, it is in another book.
     */
    suspend fun beside(forward: Boolean): InView? {
        val here = inView()
        val pages = pagedOnByOne(forward)?.run { spreads[index] }
            ?: pageSpreads.value.getOrNull(currentSpreadIndex.value + if (forward) 1 else -1)
        return when {
            here.card is BookEnd && !forward || here.card is BookStart && forward -> here.copy(card = null)
            here.card != null -> null
            pages != null -> besidePages(pages, here)
            else -> readerState.booksState.value?.let { books ->
                val card =
                    if (forward) BookEnd(books.currentBook, books.nextBook)
                    else BookStart(books.currentBook, books.previousBook)
                here.copy(card = card)
            }
        }
    }

    private suspend fun besidePages(metadata: List<PageMetadata>, here: InView): InView {
        val pages = soFar(metadata)
        val inViewNow = here.spread.pages.map { it.metadata }
        val staying = pages.singleOrNull { it.metadata in inViewNow }
        val isAlone = pages.size == 1 && sideOf(0, metadata, layout.value, readingDirection.value) != 0
        // from the cover to page 2, or back: what stays is the empty page between them, the cover's inside
        val isOpening = isAlone && inViewNow.size == 1 && (metadata + inViewNow).run {
            any { it.isAfterCover(layout.value) } && any { it.pageNumber == 1 && !it.isLandscape() }
        }
        fun stayingWidth(width: Float, page: Float?) =
            if (isOpening) min(width, here.width) / 2 else page ?: 0f
        // not loaded: it is shown with the zoom of the page before it, until it is (see [loadSpread])
        if (pages.any { it.imageResult == null }) {
            val widths = pages.associateWith { widthOf(it, metadata) * here.at.scale }
            val width = widths.values.sum() * if (isAlone) 2 else 1
            return InView(PageSpread(pages, layout.value), null, here.at, width, stayingWidth(width, widths[staying]))
        }
        val loaded = completeLoadJob(pages)
        val at = loaded.scale.transformation.value
        val width = loaded.scale.widthInView()
        val stays = stayingWidth(width, staying?.let { widthOf(it, metadata) * at.scale })
        return InView(loaded.spread, null, at, width, stays)
    }

    /** The pages as they are now: one not loaded yet has no picture. */
    private suspend fun soFar(pages: List<PageMetadata>): List<Page> = pages.map { page ->
        val fetch = imageCache.get(page.toPageId())
        if (fetch != null && fetch.isCompleted && !fetch.isCancelled) fetch.await() else Page(page, null)
    }

    /** How wide a page is drawn, one of [shown], before the zoom. */
    private suspend fun widthOf(page: Page, shown: List<PageMetadata>): Float {
        val area = screenScaleState.areaSize.value
        val most = getMaxPageSize(shown, area)
        val image = (page.imageResult as? ReaderImageResult.Success)?.image
        val size = image?.calculateSizeForArea(most, readerState.imageStretchToFit.value)
        return size?.width?.toFloat() ?: (area.height * LOADING_PAGE_RATIO).coerceAtMost(most.width.toFloat())
    }

    /** With two pages side by side: the book paired anew, one page on (or back). Null: one page, or no more. */
    private fun pagedOnByOne(forward: Boolean): PagedOn? {
        if (layout.value == SINGLE_PAGE || transitionPage.value != null) return null
        return onByOne(pageSpreads.value, currentSpreadIndex.value, forward, layout.value == DOUBLE_PAGES)
    }

    /**
     * fork (23 Dec, the owner: "the pages move one at a time so that splash pages don't get missed"): of two pages side
     * by side one stays, so a picture over two pages comes together at some point however they are paired. Every way of
     * turning does it, keys, clicks and taps too (26 Dec; until then only a swipe). False: one page at a time, or none
     * left that way.
     */
    private fun goOnByOne(forward: Boolean): Boolean {
        val next = pagedOnByOne(forward) ?: return false
        pageChangeFlow.tryEmit(Unit)
        // before the pages are paired anew: what is still being shown goes by the old numbers
        pageLoadScope.coroutineContext.cancelChildren()
        pageSpreads.value = next.spreads
        currentSpreadIndex.value = next.index
        val pageNumber = next.spreads[next.index].last().pageNumber
        stateScope.launch { readerState.onProgressChange(pageNumber) }
        loadPage(next.index)
        return true
    }

    /**
     * fork (23 Dec): going to a page puts the card before or after the book away, here and nowhere else. Not once the
     * page has loaded: the next turn may have brought the next card by then ("Next up"), which went away again (CI run
     * 314). Nor when the pages shown are loaded again: turning the device put the card away.
     */
    fun onPageChange(page: Int) {
        transitionPage.value = null
        if (currentSpreadIndex.value == page) return
        pageChangeFlow.tryEmit(Unit)
        loadPage(page)
    }

    /** fork: Try again on a failed page: forget the shown pages' cached results (failures too) and load again. */
    fun retryCurrentSpread() {
        currentSpread.value.pages.forEach { imageCache.invalidate(it.metadata.toPageId()) }
        loadPage(currentSpreadIndex.value)
    }

    fun moveToLastPage() {
        transitionPage.value = null
        val lastPageIndex = pageSpreads.value.size - 1
        if (currentSpreadIndex.value == lastPageIndex) return
        pageChangeFlow.tryEmit(Unit)
        loadPage(lastPageIndex)
    }

    private fun loadPage(spreadIndex: Int) {
        if (spreadIndex != currentSpreadIndex.value) {
            val pageNumber = pageSpreads.value[spreadIndex].last().pageNumber
            stateScope.launch { readerState.onProgressChange(pageNumber) }
            currentSpreadIndex.value = spreadIndex
        }

        // fork (10 Dec): only the showing of the spread turned from ends here. Every download used to be cancelled
        // too, the page turned to among them, which then started again from nothing: on a slow server each turn made
        // before a page had fully arrived meant waiting for all of it again. Downloads still wanted go on; those of
        // pages outside the new range (a jump with the slider) are stopped
        pageLoadScope.coroutineContext.cancelChildren()
        val range = getSpreadLoadRange(spreadIndex)
        stopFetchesOutside(range)
        // as they are paired now: it goes on beside this, and D may pair them anew meanwhile
        val spreads = pageSpreads.value
        pageLoadScope.launch { loadSpread(spreads, spreadIndex, range) }
    }

    private fun stopFetchesOutside(range: IntRange) {
        val spreads = pageSpreads.value
        val wanted = range.flatMap { spreads.getOrNull(it).orEmpty() }.map { it.toPageId() }.toSet()
        imageCache.asMap().forEach { (key, fetch) ->
            val pageId = key as? PageId ?: return@forEach
            if (fetch.isActive && pageId !in wanted) {
                fetch.cancel()
                imageCache.invalidate(pageId)
            }
        }
    }

    /**
     * fork (24 Dec): it doesn't set [currentSpreadIndex], which [loadPage] has done: with the pages paired anew at the
     * very moment one had loaded, the old place came back, which was another page then.
     */
    private suspend fun loadSpread(spreads: List<List<PageMetadata>>, loadSpreadIndex: Int, loadRange: IntRange) {
        logger.info { "loading spreads $loadRange around $loadSpreadIndex (local=${readerState.isLocalCopy.value})" }
        val currentSpreadMetadata = spreads[loadSpreadIndex]
        val currentSpreadJob = launchSpreadLoadJob(currentSpreadMetadata)

        // fork (10 Dec): the spreads ahead first, then the one behind: only two pages are asked of a server at a time
        // (RemoteBookApi), and the page just left was asked before the next one
        val ahead = loadRange.filter { it > loadSpreadIndex }
        val behind = loadRange.filter { it < loadSpreadIndex }
        val fetched = (ahead + behind).associateWith { fetchPages(spreads[it]) }
        pageLoadScope.launch {
            awaitDrawn(currentSpreadJob.await().spread.pages)
            fetched
                .filterKeys { it <= loadSpreadIndex + readerState.preloadAhead() }
                .values.forEach { drawAhead(it) }
        }

        if (currentSpreadJob.isActive) {
            delay(10)
            if (currentSpreadJob.isActive) {
                // fork (23 Dec): of two pages the one that is there already stays, it isn't "Downloading" again
                val pagesSoFar = soFar(currentSpreadMetadata)
                // another page was turned to meanwhile
                currentCoroutineContext().ensureActive()
                currentSpread.value = PageSpread(pagesSoFar, layout.value)
            }
        }

        val completedPagesJob = currentSpreadJob.await()
        currentSpread.value = completedPagesJob.spread

        val newScale = completedPagesJob.scale
        screenScaleState.apply(newScale)
    }

    data class PagesLoadJob(
        val spread: PageSpread,
        val scale: ScreenScaleState
    )

    private fun fetchPages(pagesMeta: List<PageMetadata>): List<Deferred<Page>> =
        pagesMeta.map { meta ->
            val pageId = meta.toPageId()
            val cached = imageCache.get(pageId)

            if (cached != null && !cached.isCancelled) cached
            else pageFetchScope.async {
                val imageResult = imageLoader.loadReaderImage(meta.bookId, meta.pageNumber, meta.fileVersion)
                Page(meta, imageResult)
            }.also { imageCache.put(pageId, it) }
        }

    private fun launchSpreadLoadJob(pagesMeta: List<PageMetadata>): Deferred<PagesLoadJob> {
        val pages = fetchPages(pagesMeta)
        return pageLoadScope.async {
            val completed = pages.awaitAll()
            completeLoadJob(completed)
        }
    }

    private suspend fun completeLoadJob(pages: List<Page>): PagesLoadJob {
        val containerSize = screenScaleState.areaSize.value
        val maxPageSize = getMaxPageSize(pages.map { it.metadata }, containerSize)
        val newScale = calculateScreenScale(
            pages,
            areaSize = containerSize,
            maxPageSize = maxPageSize,
            scaleType = scaleType.value,
            displayLayout = layout.value,
            stretchToFit = readerState.imageStretchToFit.value
        )
        val spread = PageSpread(pages, layout.value)
        when (readingDirection.value) {
            LEFT_TO_RIGHT -> newScale.addPan(
                Offset(
                    newScale.offsetXLimits.value.endInclusive,
                    newScale.offsetYLimits.value.endInclusive
                )
            )

            RIGHT_TO_LEFT -> newScale.addPan(
                Offset(
                    newScale.offsetXLimits.value.start,
                    newScale.offsetYLimits.value.endInclusive
                )
            )
        }
        updateSpreadImageState(spread, newScale, readingDirection.value)

        return PagesLoadJob(spread, newScale)

    }

    /**
     * fork: gets a fetched spread ready to be turned to, one at a time and after the one on screen ([awaitDrawn]).
     * They were all drawn at once, so on opening a book its page shared the processor with three others and took more
     * than twice as long to appear.
     */
    private suspend fun drawAhead(pages: List<Deferred<Page>>) {
        val fetched = pages.awaitAll()
        completeLoadJob(fetched)
        awaitDrawn(fetched)
    }

    /** Until each of [pages] is drawn or has failed; [DRAW_WAIT] at most, so a page never drawn holds up nothing. */
    private suspend fun awaitDrawn(pages: List<Page>) {
        withTimeoutOrNull(DRAW_WAIT) {
            pages.mapNotNull { it.imageResult?.image }.forEach { image ->
                combine(image.painter, image.error) { painter, error -> painter != null || error != null }.first { it }
            }
        }
    }

    // fork (23 Dec): a page alone has half of the width too, as it has with one beside it: both can be on the screen at
    // once while it is swiped over, and there is one picture for them
    private fun getMaxPageSize(pages: List<PageMetadata>, containerSize: IntSize): IntSize {
        val hasOtherSide = pages.size == 1 && sideOf(0, pages, layout.value, readingDirection.value) != 0
        return IntSize(
            width = containerSize.width / if (hasOtherSide) 2 else pages.size,
            height = containerSize.height
        )
    }

    /**
     * fork (23 Dec): the pages shown now, again, after the layout, the scale or the window's size changed. Between two
     * books there are none, and the next book comes with the new values anyway: this used to end in an error.
     */
    private fun loadShownAgain(page: PageMetadata? = pageBeingRead()) {
        val index = page?.let { spreadIndexOf(it) } ?: return
        if (index < 0) return
        if (currentSpread.value.pages.isEmpty()) currentSpreadIndex.value = index else loadPage(index)
    }

    /**
     * fork (24 Dec): the page being read stays the same one while the pages are paired in other ways, until it is
     * turned. It was always the first one shown: from page 4 through all layouts (4 and 5, 3 and 4) back to one page
     * was page 3.
     */
    private var pageRead: PageMetadata? = null

    private fun pageBeingRead(): PageMetadata? {
        val shown = pageSpreads.value.getOrNull(currentSpreadIndex.value).orEmpty()
        val read = shown.find { it.bookId == pageRead?.bookId && it.pageNumber == pageRead?.pageNumber }
        return (read ?: shown.firstOrNull()).also { pageRead = it }
    }

    private fun pairAnew(layout: PageDisplayLayout, offset: Boolean) {
        val pages = readerState.booksState.value?.currentBookPages ?: return
        val page = pageBeingRead()
        pageSpreads.value = pairPages(pages, layout, offset)
        loadShownAgain(page)
    }

    private fun spreadIndexOf(page: PageMetadata): SpreadIndex {
        return pageSpreads.value.indexOfFirst { spread ->
            spread.any { it.pageNumber == page.pageNumber }
        }
    }

    private fun getSpreadLoadRange(spreadIndex: Int): IntRange {
        val spreads = pageSpreads.value
        return (spreadIndex - 1).coerceAtLeast(0)..(spreadIndex + readerState.fetchAhead())
            .coerceAtMost(spreads.size - 1)
    }

    fun onLayoutChange(layout: PageDisplayLayout) {
        this.layout.value = layout
        stateScope.launch { settingsRepository.putPagedReaderDisplayLayout(layout) }

        pairAnew(layout, layoutOffset.value)
    }

    fun onLayoutCycle() {
        val options = PageDisplayLayout.entries
        val newLayout = options[(layout.value.ordinal + 1) % options.size]
        onLayoutChange(newLayout)
    }

    fun onLayoutOffsetChange(offset: Boolean) {
        val currentLayout = layout.value
        if (currentLayout == SINGLE_PAGE) return
        this.layoutOffset.value = offset

        pairAnew(currentLayout, offset)
    }

    fun onScaleTypeChange(scale: LayoutScaleType) {
        this.scaleType.value = scale
        loadShownAgain()
        stateScope.launch { settingsRepository.putPagedReaderScaleType(scale) }
    }

    fun onScaleTypeCycle() {
        val options = LayoutScaleType.entries
        val newScale = options[(scaleType.value.ordinal + 1) % options.size]
        onScaleTypeChange(newScale)
    }

    fun onReadingDirectionChange(readingDirection: PagedReadingDirection) {
        this.readingDirection.value = readingDirection
        stateScope.launch { settingsRepository.putPagedReaderReadingDirection(readingDirection) }
    }

    private suspend fun calculateScreenScale(
        pages: List<Page>,
        areaSize: IntSize,
        maxPageSize: IntSize,
        scaleType: LayoutScaleType,
        displayLayout: PageDisplayLayout,
        stretchToFit: Boolean,
    ): ScreenScaleState {
        val scaleState = ScreenScaleState()
        scaleState.setAreaSize(areaSize)

        val fitToScreenSize = fitToScreenZoom(pages, maxPageSize, displayLayout)
        scaleState.setTargetSize(fitToScreenSize.toSize())

        val actualSpreadSize = pages.map {
            when (val result = it.imageResult) {
                is ReaderImageResult.Error, null -> maxPageSize
                is ReaderImageResult.Success -> result.image.getOriginalImageSize().getOrDefault(maxPageSize)
            }
        }.fold(IntSize.Zero) { total, current ->
            IntSize(
                (total.width + current.width),
                max(total.height, current.height)
            )
        }

        when (scaleType) {
            LayoutScaleType.SCREEN -> scaleState.setZoom(0f)
            LayoutScaleType.FIT_WIDTH -> {
                if (!stretchToFit && areaSize.width > actualSpreadSize.width) {
                    val newZoom = zoomForOriginalSize(
                        actualSpreadSize,
                        fitToScreenSize,
                        scaleState.scaleFor100PercentZoom()
                    )
                    scaleState.setZoom(newZoom.coerceAtMost(1.0f))
                } else if (fitToScreenSize.width < areaSize.width) scaleState.setZoom(1f)
                else scaleState.setZoom(0f)
            }

            LayoutScaleType.FIT_HEIGHT -> {
                if (!stretchToFit && areaSize.height > actualSpreadSize.height) {
                    val newZoom = zoomForOriginalSize(
                        actualSpreadSize,
                        fitToScreenSize,
                        scaleState.scaleFor100PercentZoom()
                    )
                    scaleState.setZoom(newZoom.coerceAtMost(1.0f))

                } else if (fitToScreenSize.height < areaSize.height) scaleState.setZoom(1f)
                else scaleState.setZoom(0f)
            }

            LayoutScaleType.ORIGINAL -> {
                if (actualSpreadSize.width > areaSize.width || actualSpreadSize.height > areaSize.height) {
                    val newZoom = zoomForOriginalSize(
                        actualSpreadSize,
                        fitToScreenSize,
                        scaleState.scaleFor100PercentZoom()
                    )
                    scaleState.setZoom(newZoom)

                } else scaleState.setZoom(0f)
            }
        }

        return scaleState
    }

    private suspend fun fitToScreenZoom(
        pages: List<Page>,
        maxPageSize: IntSize,
        displayLayout: PageDisplayLayout,
    ): IntSize {
        return when (displayLayout) {
            SINGLE_PAGE -> {
                check(pages.size == 1)
                val imageResult = pages.first().imageResult
                when (imageResult) {
                    is ReaderImageResult.Error, null -> maxPageSize
                    is ReaderImageResult.Success ->
                        imageResult.image.calculateSizeForArea(maxPageSize, true) ?: maxPageSize
                }
            }

            DOUBLE_PAGES, DOUBLE_PAGES_NO_COVER -> {
                if (pages.size == 1 && !pages.first().metadata.isLandscape()) {
                    val imageResult = pages.first().imageResult
                    val singlePageSize = when (imageResult) {
                        is ReaderImageResult.Error, null -> maxPageSize
                        is ReaderImageResult.Success ->
                            imageResult.image.calculateSizeForArea(maxPageSize, true) ?: maxPageSize
                    }
                    IntSize(singlePageSize.width * 2, singlePageSize.height)
                } else {
                    pages
                        .map {
                            when (it.imageResult) {
                                is ReaderImageResult.Error, null -> maxPageSize
                                is ReaderImageResult.Success ->
                                    it.imageResult.image.calculateSizeForArea(maxPageSize, true) ?: maxPageSize

                            }
                        }
                        .reduce { total, current ->
                            IntSize(
                                width = (total.width + current.width),
                                height = max(total.height, current.height)
                            )
                        }
                }
            }
        }

    }

    private fun zoomForOriginalSize(originalSize: IntSize, targetSize: IntSize, scaleFor100Percent: Float): Float {
        return max(
            originalSize.width.toFloat() / targetSize.width,
            originalSize.height.toFloat() / targetSize.height
        ) / scaleFor100Percent
    }


    /**
     * fork (26 Dec): with the layout the pages were put together for: [layout][PagedReaderState.layout] is the new one
     * at once, while the pages are those of the old one until the others are there. From pages 3 and 4 back to one page
     * that showed page 3, and then 4, the one being read: D seemed to turn the page.
     */
    data class PageSpread(val pages: List<Page>, val layout: PageDisplayLayout = SINGLE_PAGE)

    data class Page(
        val metadata: PageMetadata,
        val imageResult: ReaderImageResult?,
    )


    sealed interface TransitionPage {
        val currentBook: KomeliaBook

        /** The one it leads to. */
        val otherBook: KomeliaBook?

        data class BookEnd(
            override val currentBook: KomeliaBook,
            val nextBook: KomeliaBook?,
        ) : TransitionPage {
            override val otherBook get() = nextBook
        }

        data class BookStart(
            override val currentBook: KomeliaBook,
            val previousBook: KomeliaBook?,
        ) : TransitionPage {
            override val otherBook get() = previousBook
        }
    }
}
