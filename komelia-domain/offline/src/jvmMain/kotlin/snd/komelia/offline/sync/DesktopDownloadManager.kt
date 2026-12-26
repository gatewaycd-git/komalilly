// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komelia.offline.sync.model.LoggedEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logInfo
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.book.KomgaBookId

private val downloadsSemaphore = Semaphore(4)

/**
 *  Do all the work on caller coroutine
 *  Tasks should be executed in the context of [snd.komelia.offline.tasks.TaskHandler]
 *  which would make them persistent across app restarts
 */
class DesktopDownloadManager(
    private val bookDownloadService: BookDownloadService,
    private val logsJournalRepository: LogJournalRepository,
    private val sharedEvents: MutableSharedFlow<DownloadEvent>,
) : PlatformDownloadManager {
    /** The requests for each book not done with yet, the first one first. */
    private val bookJobs = mutableMapOf<KomgaBookId, List<Job>>()
    private val mutex = Mutex()

    override suspend fun launchBookDownload(bookId: KomgaBookId) {
        val own = currentCoroutineContext().job
        val before = mutex.withLock {
            bookJobs[bookId].orEmpty().also { bookJobs[bookId] = it + own }
        }
        try {
            // fork (24 Dec): asked for again: done when the one before it is, unless that one was cancelled. It ended
            // at once, and took the running one's place here and in the queue with it: that one couldn't be cancelled
            // any more, and wasn't taken up again at the next start
            before.joinAll()
            if (before.any { !it.isCancelled }) return

            // shown as waiting until the download reports progress
            sharedEvents.emit(DownloadEvent.BookDownloadQueued(bookId))
            downloadsSemaphore.withPermit {
                bookDownloadService.downloadBook(bookId).collect {
                    sharedEvents.emit(it)
                    when (it) {
                        is DownloadEvent.BookDownloadProgress -> {}
                        is DownloadEvent.BookDownloadQueued -> {}
                        is DownloadEvent.BookDownloadCompleted ->
                            logsJournalRepository.logInfo(LoggedEvent.DOWNLOADED, it.book.metadata.title)
                        is DownloadEvent.BookDownloadError -> logsJournalRepository.logError(
                            it.error, LoggedEvent.NOT_DOWNLOADED, it.book?.metadata?.title ?: it.bookId.value,
                        )
                    }
                }
            }

        } catch (e: Exception) {
            sharedEvents.emit(
                DownloadEvent.BookDownloadError(bookId = bookId, error = e)
            )
            currentCoroutineContext().ensureActive()
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    val others = bookJobs[bookId].orEmpty() - own
                    if (others.isEmpty()) bookJobs.remove(bookId) else bookJobs[bookId] = others
                }
            }
        }
    }

    override suspend fun cancelBookDownload(bookId: KomgaBookId) {
        // they leave the list as they end: a new request waits for that, so that no two write the same file
        mutex.withLock { bookJobs[bookId]?.forEach { it.cancel() } }
    }
}