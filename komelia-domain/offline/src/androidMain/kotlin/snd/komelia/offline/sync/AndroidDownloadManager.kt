// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komelia.offline.sync.model.DownloadEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import snd.komga.client.book.KomgaBookId
import java.util.concurrent.TimeUnit

/**
 *  recommended way to manage long-running download tasks
 *  should be able to execute and reschedule the work even if app is killed in background
 *  https://developer.android.com/reference/androidx/work/WorkManager
 */
class AndroidDownloadManager(
    private val context: Context,
    /** Whether downloads should wait for Wi-Fi (an unmetered network) instead of any connection. */
    private val wifiOnly: suspend () -> Boolean,
    private val events: MutableSharedFlow<DownloadEvent>,
) : PlatformDownloadManager {

    override suspend fun launchBookDownload(bookId: KomgaBookId) {
        // shown as waiting until the worker reports progress (it may wait for Wi-Fi)
        events.emit(DownloadEvent.BookDownloadQueued(bookId))

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                Data.Builder()
                    .putString(BOOK_ID_DATA_KEY, bookId.value)
                    .build()
            )
            // wait for a connection (Wi-Fi only by default) instead of failing immediately; retried downloads back
            // off exponentially
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (wifiOnly()) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(bookId.value, ExistingWorkPolicy.REPLACE, request)
    }

    override suspend fun cancelBookDownload(bookId: KomgaBookId) {
        WorkManager.getInstance(context)
            .cancelUniqueWork(bookId.value)
    }
}