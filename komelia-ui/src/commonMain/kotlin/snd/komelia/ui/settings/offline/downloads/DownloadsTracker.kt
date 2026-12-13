// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import snd.komelia.offline.sync.RarDownloadRefusedException
import snd.komelia.AppNotifications
import snd.komelia.AppNotification
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import snd.komelia.ui.error.plainErrorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId

/** One book in the Downloads screen. */
data class DownloadEntry(
    val bookId: KomgaBookId,
    val title: String,
    val state: State,
    val completedBytes: Long = 0,
    val totalBytes: Long = 0,
    val error: String? = null,
    /** For grouping by series on the Downloads screen; empty until known. */
    val seriesTitle: String = "",
    /** File size, shown next to finished downloads; 0 until known. */
    val sizeBytes: Long = 0,
    /** For the downloading badge on series cards; null until known. */
    val seriesId: KomgaSeriesId? = null,
    /** fork: false when trying again can only fail the same way (a CBR book): no retry button */
    val canRetry: Boolean = true,
    /** fork: waiting because it was interrupted; it tries again by itself */
    val interrupted: Boolean = false,
) {
    enum class State { WAITING, DOWNLOADING, FAILED, CANCELLED, DONE }
}

/**
 * App-wide record of this session's downloads, so the Downloads screen also shows what's queued or waiting
 * (e.g. for Wi-Fi) and what failed, not only what happens while a screen is open.
 */
class DownloadsTracker(
    events: SharedFlow<DownloadEvent>,
    private val taskEmitter: OfflineTaskEmitter,
    private val bookApi: KomgaBookApi,
    private val scope: CoroutineScope,
    /** fork: for one toast when CBR books are refused */
    private val notifications: AppNotifications? = null,
) {
    // fork: CBR books refused in a moment (a series download refuses them one by one) make one toast
    private val refusedRar = Mutex()
    private var refusedRarCount = 0
    private var refusedRarToast: Job? = null

    private val entriesMap = MutableStateFlow<Map<KomgaBookId, DownloadEntry>>(emptyMap())
    val entries: StateFlow<Map<KomgaBookId, DownloadEntry>> = entriesMap.asStateFlow()

    /**
     * Series with a book downloading or waiting to: the progress (0..1) of the book being downloaded, or null
     * when the series' books are only waiting. For the downloading badge on series cards.
     */
    val activeSeries: StateFlow<Map<KomgaSeriesId, Float?>> = entriesMap.map { entries ->
        val result = HashMap<KomgaSeriesId, Float?>()
        for (entry in entries.values) {
            val seriesId = entry.seriesId ?: continue
            when (entry.state) {
                DownloadEntry.State.DOWNLOADING ->
                    result[seriesId] = if (entry.totalBytes > 0) entry.completedBytes / entry.totalBytes.toFloat()
                        else 0f

                DownloadEntry.State.WAITING -> if (seriesId !in result) result[seriesId] = null
                else -> {}
            }
        }
        result as Map<KomgaSeriesId, Float?>
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, emptyMap())

    init {
        scope.launch { events.collect { onEvent(it) } }
    }

    fun cancel(bookId: KomgaBookId) {
        scope.launch { taskEmitter.cancelBookDownload(bookId) }
        // a download that hasn't started yet sends no event when cancelled
        entriesMap.update { current ->
            val entry = current[bookId] ?: return@update current
            if (entry.state == DownloadEntry.State.WAITING) {
                current + (bookId to entry.copy(state = DownloadEntry.State.CANCELLED))
            } else {
                current
            }
        }
    }

    fun retry(bookId: KomgaBookId) {
        scope.launch { taskEmitter.downloadBook(bookId) }
    }

    /** Removes finished, failed and cancelled entries from the list. */
    fun clearFinished() {
        entriesMap.update { current ->
            current.filterValues {
                it.state == DownloadEntry.State.WAITING || it.state == DownloadEntry.State.DOWNLOADING
            }
        }
    }

    private suspend fun onEvent(event: DownloadEvent) {
        when (event) {
            is DownloadEvent.BookDownloadQueued -> {
                val known = entriesMap.value[event.bookId]?.title
                put(event.bookId, DownloadEntry(event.bookId, known ?: event.bookId.value, DownloadEntry.State.WAITING))
                if (known == null) scope.launch {
                    val book = runCatching { bookApi.getOne(event.bookId) }.getOrNull() ?: return@launch
                    entriesMap.update { current ->
                        val entry = current[event.bookId] ?: return@update current
                        current + (event.bookId to entry.copy(
                            title = book.metadata.title,
                            seriesTitle = book.seriesTitle,
                            sizeBytes = book.sizeBytes,
                            seriesId = book.seriesId,
                        ))
                    }
                }
            }

            is DownloadEvent.BookDownloadProgress -> put(
                event.bookId,
                DownloadEntry(
                    bookId = event.bookId,
                    title = event.book.metadata.title,
                    state = DownloadEntry.State.DOWNLOADING,
                    completedBytes = event.completed,
                    totalBytes = event.total,
                    seriesTitle = event.book.seriesTitle,
                    sizeBytes = event.book.sizeBytes,
                    seriesId = event.book.seriesId,
                )
            )

            is DownloadEvent.BookDownloadCompleted -> put(
                event.bookId,
                DownloadEntry(
                    bookId = event.bookId,
                    title = event.book.metadata.title,
                    state = DownloadEntry.State.DONE,
                    seriesTitle = event.book.seriesTitle,
                    sizeBytes = event.book.sizeBytes,
                    seriesId = event.book.seriesId,
                )
            )

            is DownloadEvent.BookDownloadError -> onError(event)
        }
    }

    private suspend fun onError(event: DownloadEvent.BookDownloadError) {
        if (event.error is RarDownloadRefusedException) toastRefusedRar()
        val title = event.book?.metadata?.title ?: entriesMap.value[event.bookId]?.title ?: event.bookId.value
        val cancelled = event.error is CancellationException
        put(
            event.bookId,
            DownloadEntry(
                bookId = event.bookId,
                title = title,
                state = when {
                    cancelled -> DownloadEntry.State.CANCELLED
                    event.willRetry -> DownloadEntry.State.WAITING
                    else -> DownloadEntry.State.FAILED
                },
                error = if (cancelled || event.willRetry) null else plainErrorText(event.error),
                interrupted = event.willRetry && !cancelled,
                canRetry = event.error !is RarDownloadRefusedException,
            )
        )
    }

    private fun put(bookId: KomgaBookId, entry: DownloadEntry) {
        entriesMap.update { current ->
            // keep series and size learned from an earlier event when this one doesn't carry them
            val previous = current[bookId]
            val merged = entry.copy(
                seriesTitle = entry.seriesTitle.ifEmpty { previous?.seriesTitle ?: "" },
                sizeBytes = if (entry.sizeBytes > 0) entry.sizeBytes else previous?.sizeBytes ?: 0,
                seriesId = entry.seriesId ?: previous?.seriesId,
            )
            current + (bookId to merged)
        }
    }

    /** One toast for the CBR books refused within [RAR_TOAST_GATHER]: the first refusal waits for the rest. */
    private fun toastRefusedRar() {
        scope.launch {
            refusedRar.withLock {
                refusedRarCount++
                if (refusedRarToast?.isActive == true) return@withLock
                refusedRarToast = scope.launch {
                    delay(RAR_TOAST_GATHER)
                    val count = refusedRar.withLock { refusedRarCount.also { refusedRarCount = 0 } }
                    notifications?.add(AppNotification.Normal(refusedRarText(count)))
                }
            }
        }
    }

}

private val RAR_TOAST_GATHER = 1.5.seconds

/** The toast's words: a CBR book, or a number of them, weren't downloaded, and why. */
internal fun refusedRarText(count: Int): String {
    return if (count == 1) {
        "A CBR (RAR) book wasn't downloaded: CBR can't be downloaded yet. Read it streamed; downloading is planned " +
            "for a future version."
    } else {
        "$count CBR (RAR) books weren't downloaded: CBR can't be downloaded yet. Read them streamed; downloading is " +
            "planned for a future version."
    }
}
