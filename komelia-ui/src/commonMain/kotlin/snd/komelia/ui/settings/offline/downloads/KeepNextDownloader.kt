// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.ui.book.BooksFilterState.BooksSort
import snd.komelia.ui.error.isToldByServerCheck
import snd.komga.client.book.KomgaBookId
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Duration.Companion.hours
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.offline.downloads.KeepNextDownloader")
const val DEFAULT_KEEP_NEXT = 2

/** How long a book this device couldn't take is left alone. */
private val WAIT_AFTER_FAILURE = 1.hours

/**
 * "Keep next books downloaded": for each series the user switched it on for, keeps the next N unfinished
 * books (the one being read included) downloaded. Runs while online against the server, when the switch is
 * turned on, when the app (re)connects, and when read progress changes. Downloads follow the Wi-Fi-only
 * setting; nothing is ever deleted automatically.
 */
@OptIn(FlowPreview::class)
class KeepNextDownloader(
    private val settings: OfflineSettingsRepository,
    private val bookApi: KomgaBookApi,
    private val taskEmitter: OfflineTaskEmitter,
    downloadEvents: SharedFlow<DownloadEvent>,
    komgaEvents: SharedFlow<KomgaEvent>,
    /** Emits whenever the data source switches (server, offline, server-down fallback). */
    dataSource: Flow<Any>,
    /** Whether the app currently talks to the real server (not offline, not the server-down fallback). */
    private val isOnline: () -> Boolean,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    /** Experimental switch (Settings > Experimental); while off nothing is downloaded and the UI is hidden. */
    val enabled: StateFlow<Boolean> = settings.getKeepNextEnabled()
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun setEnabled(enabled: Boolean) {
        scope.launch {
            settings.putKeepNextEnabled(enabled)
            if (enabled) refreshAll()
        }
    }

    /** Series id -> how many unfinished books to keep downloaded ahead. */
    val keepSeries: StateFlow<Map<String, Int>> = settings.getKeepNextSeries()
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Books queued by this helper and not finished yet, so they aren't queued (and restarted) twice. */
    private val requested = mutableSetOf<KomgaBookId>()

    /**
     * fork (23 Dec): books this device couldn't take (the card is out, no room), and when. They are left alone for
     * [WAIT_AFTER_FAILURE]: each bit of reading asked for them again, and each time a notice would say it failed.
     */
    private val failedAt = mutableMapOf<KomgaBookId, TimeMark>()
    private val mutex = Mutex()
    private val refreshRequests = MutableSharedFlow<Unit>(1, 0, BufferOverflow.DROP_OLDEST)

    init {
        downloadEvents.onEach { event ->
            // one that tries again by itself is still on its way
            val failed = event is DownloadEvent.BookDownloadError && !event.willRetry
            if (event is DownloadEvent.BookDownloadCompleted || failed) {
                mutex.withLock {
                    requested.remove(event.bookId)
                    failedAt.remove(event.bookId)
                    if (event is DownloadEvent.BookDownloadError && event.isTheDevices())
                        failedAt[event.bookId] = time.markNow()
                }
            }
        }.launchIn(scope)
        komgaEvents.onEach { event ->
            if (event is KomgaEvent.ReadProgressEvent || event is KomgaEvent.ReadProgressSeriesEvent) {
                refreshRequests.tryEmit(Unit)
            }
        }.launchIn(scope)
        dataSource.distinctUntilChanged().onEach {
            delay(3000) // let the switch settle (login, sync)
            refreshRequests.tryEmit(Unit)
        }.launchIn(scope)
        refreshRequests.debounce(5000).onEach { refreshAll() }.launchIn(scope)
    }

    /** Switches it on (with [count] books, default 2) or off for a series. */
    fun setKeep(seriesId: KomgaSeriesId, enabled: Boolean, count: Int = DEFAULT_KEEP_NEXT) {
        scope.launch {
            val current = settings.getKeepNextSeries().first()
            settings.putKeepNextSeries(if (enabled) current + (seriesId.value to count) else current - seriesId.value)
            if (enabled) refresh(seriesId, count)
        }
    }

    private suspend fun refreshAll() {
        settings.getKeepNextSeries().first().forEach { (id, count) -> refresh(KomgaSeriesId(id), count) }
    }

    private suspend fun refresh(seriesId: KomgaSeriesId, count: Int) {
        if (!isOnline() || !settings.getKeepNextEnabled().first()) return
        try {
            val books = bookApi.getBookList(
                conditionBuilder = allOfBooks { seriesId { isEqualTo(seriesId) } },
                pageRequest = KomgaPageRequest(unpaged = true, sort = BooksSort.NUMBER_ASC.komgaSort),
            ).content
            val firstOpen = books.indexOfFirst { it.readProgress?.completed != true }
            if (firstOpen < 0) return
            val targets = books.drop(firstOpen)
                // unavailable (deleted on the server) books have no file to download, so they don't count among
                // the next [count]: skipped before picking them, so the next readable book is kept instead
                .filter { it.readProgress?.completed != true && !it.deleted }
                .take(count)
                .filter { !it.downloaded }
            for (book in targets) {
                val queue = mutex.withLock {
                    val failedLately = failedAt[book.id]?.let { it.elapsedNow() < WAIT_AFTER_FAILURE } == true
                    !failedLately && requested.add(book.id)
                }
                if (queue) {
                    logger.info { "keep next downloaded: queueing ${book.metadata.title}" }
                    taskEmitter.downloadBook(book.id)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "keep next downloaded: failed to refresh series $seriesId" }
        }
    }
}

/** Not cancelled, and not the server not answering: that is tried again as soon as it does. */
private fun DownloadEvent.BookDownloadError.isTheDevices() =
    error !is CancellationException && !isToldByServerCheck(error)
