// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komga.client.book.KomgaBookId

/** One book in the Downloads screen. */
data class DownloadEntry(
    val bookId: KomgaBookId,
    val title: String,
    val state: State,
    val completedBytes: Long = 0,
    val totalBytes: Long = 0,
    val error: String? = null,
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
) {
    private val entriesMap = MutableStateFlow<Map<KomgaBookId, DownloadEntry>>(emptyMap())
    val entries: StateFlow<Map<KomgaBookId, DownloadEntry>> = entriesMap.asStateFlow()

    init {
        scope.launch { events.collect { onEvent(it) } }
    }

    fun cancel(bookId: KomgaBookId) {
        scope.launch { taskEmitter.cancelBookDownload(bookId) }
        // a download that hasn't started yet sends no event when cancelled
        entriesMap.update { current ->
            val entry = current[bookId] ?: return@update current
            if (entry.state == DownloadEntry.State.WAITING) current + (bookId to entry.copy(state = DownloadEntry.State.CANCELLED))
            else current
        }
    }

    fun retry(bookId: KomgaBookId) {
        scope.launch { taskEmitter.downloadBook(bookId) }
    }

    /** Removes finished, failed and cancelled entries from the list. */
    fun clearFinished() {
        entriesMap.update { current ->
            current.filterValues { it.state == DownloadEntry.State.WAITING || it.state == DownloadEntry.State.DOWNLOADING }
        }
    }

    private fun onEvent(event: DownloadEvent) {
        when (event) {
            is DownloadEvent.BookDownloadQueued -> {
                val known = entriesMap.value[event.bookId]?.title
                put(event.bookId, DownloadEntry(event.bookId, known ?: event.bookId.value, DownloadEntry.State.WAITING))
                if (known == null) scope.launch {
                    val title = runCatching { bookApi.getOne(event.bookId).metadata.title }.getOrNull() ?: return@launch
                    entriesMap.update { current ->
                        val entry = current[event.bookId] ?: return@update current
                        current + (event.bookId to entry.copy(title = title))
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
                )
            )

            is DownloadEvent.BookDownloadCompleted -> put(
                event.bookId,
                DownloadEntry(event.bookId, event.book.metadata.title, DownloadEntry.State.DONE)
            )

            is DownloadEvent.BookDownloadError -> {
                val title = event.book?.metadata?.title ?: entriesMap.value[event.bookId]?.title ?: event.bookId.value
                val cancelled = event.error is CancellationException
                put(
                    event.bookId,
                    DownloadEntry(
                        bookId = event.bookId,
                        title = title,
                        state = if (cancelled) DownloadEntry.State.CANCELLED else DownloadEntry.State.FAILED,
                        error = if (cancelled) null else (event.error.message ?: event.error::class.simpleName),
                    )
                )
            }
        }
    }

    private fun put(bookId: KomgaBookId, entry: DownloadEntry) {
        entriesMap.update { it + (bookId to entry) }
    }
}
