// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komelia.offline.sync.model.LoggedEvent
import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.PermissionChecker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.ServerResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadCompleted
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadError
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadProgress
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logInfo
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

internal const val BOOK_ID_DATA_KEY = "bookId"
private val notificationIdCounter = AtomicInteger(1)
const val DOWNLOAD_CHANNEL_ID = "downloads_channel"
private val jobLimit = Semaphore(4)
private const val MAX_DOWNLOAD_ATTEMPTS = 3

private val logger = KotlinLogging.logger("snd.komelia.offline.sync.DownloadWorker")

class DownloadWorker(
    context: Context,
    workerParams: WorkerParameters,
    private val downloadService: BookDownloadService,
    private val logsJournalRepository: LogJournalRepository,
    private val sharedEvents: MutableSharedFlow<DownloadEvent>,
    /** fork (23 Dec): an error in plain words; the notification used to show its raw text ("content://…"). */
    private val plainText: suspend (Throwable) -> String,
    private val texts: DownloadTexts,
) : CoroutineWorker(context, workerParams) {
    // one notification per book, shared by all retry attempts: a retry replaces the "Retrying: ..." notice of the
    // previous attempt, and success clears it (a per-attempt id left stale "Retrying" notices behind)
    private val notificationId = workerParams.inputData.getString(BOOK_ID_DATA_KEY)
        ?.let { (it.hashCode() and 0x3fffffff) + 1000 }
        ?: notificationIdCounter.incrementAndGet()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = createBaseNotification().build()

        return ForegroundInfo(
            notificationId,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    override suspend fun doWork(): Result {
        val result = jobLimit.withPermit {
            val bookId = inputData.getString(BOOK_ID_DATA_KEY)
            when {
                bookId != null -> downloadBook(KomgaBookId(bookId))
                else -> Result.failure()
            }
        }

        return result
    }


    private suspend fun downloadBook(bookId: KomgaBookId): Result {
        val isSuccess = AtomicBoolean(false)
        var lastError: Throwable? = null

        try {
            downloadService.downloadBook(bookId)
                .onEach {
                    sharedEvents.emit(if (it is BookDownloadError) it.copy(willRetry = shouldRetry(it.error)) else it)
                }
                .conflate()
                .collect {
                    when (it) {
                        is DownloadEvent.BookDownloadQueued -> {}
                        is BookDownloadProgress -> {
                            updateProgress(it)
                            delay(1000)
                        }

                        is BookDownloadCompleted -> {
                            logsJournalRepository.logInfo(LoggedEvent.DOWNLOADED, it.book.metadata.title)
                            isSuccess.set(true)
                        }

                        is BookDownloadError -> {
                            lastError = it.error
                            setErrorNotification(it, willRetry = shouldRetry(it.error))
                            val name = it.book?.metadata?.title ?: it.bookId.value
                            logsJournalRepository.logError(it.error, LoggedEvent.NOT_DOWNLOADED, name)
                            isSuccess.set(false)
                        }
                    }
                }
        } catch (e: Throwable) {
            logger.catching(e)
            lastError = e
            sharedEvents.emit(BookDownloadError(bookId = bookId, error = e, willRetry = shouldRetry(e)))
            currentCoroutineContext().ensureActive()
        } finally {
            if (isSuccess.get()) {
                applicationContext.cancelNotification(notificationId)
            }
        }

        return when {
            isSuccess.get() -> Result.success()
            lastError?.let { shouldRetry(it) } == true -> Result.retry()
            else -> Result.failure()
        }
    }

    /** Network problems are worth retrying a few times; anything else would fail the same way again. */
    private fun shouldRetry(error: Throwable): Boolean {
        if (runAttemptCount >= MAX_DOWNLOAD_ATTEMPTS - 1) return false
        return when (error) {
            is CancellationException -> false
            is ServerResponseException, is HttpRequestTimeoutException -> true
            is ResponseException -> false
            is IOException -> true
            else -> false
        }
    }

    private suspend fun setErrorNotification(event: BookDownloadError, willRetry: Boolean) {
        val notification = createBaseNotification()
        notification.setContentTitle(event.book?.metadata?.title ?: event.bookId.value)
        val errorMessage = if (event.error is CancellationException) texts.cancelled else plainText(event.error)
        val words = if (willRetry) texts.retrying(errorMessage) else errorMessage
        // all of it can be read by opening the notification: one line holds only the start
        notification.setContentText(words).setStyle(NotificationCompat.BigTextStyle().bigText(words))
        applicationContext.notify(notificationId, notification.build())
    }

    private fun updateProgress(progress: BookDownloadProgress) {
        val notification = createBaseNotification()

        // can't use long for progress
        // normalize to int range 0..1000
        val total = if (progress.total == 0L) 0 else 1000
        val completed =
            if (progress.total == 0L || progress.completed == 0L) 0
            else ((progress.completed.toFloat() / progress.total) * 1000).roundToInt()

        notification.setContentTitle(progress.book.metadata.title)
        notification.setProgress(total, completed, total == 0)

        applicationContext.notify(notificationId, notification.build())
    }

    // the permission is checked just below, in a form lint doesn't recognise
    @SuppressLint("MissingPermission")
    fun Context.notify(id: Int, notification: Notification) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            PermissionChecker.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PermissionChecker.PERMISSION_GRANTED
        ) {
            return
        }

        NotificationManagerCompat.from(this).notify(id, notification)
    }

    fun Context.cancelNotification(id: Int) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            PermissionChecker.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PermissionChecker.PERMISSION_GRANTED
        ) {
            return
        }

        NotificationManagerCompat.from(this).cancel(id)
    }

    private fun createBaseNotification(): NotificationCompat.Builder {
        return NotificationCompat.Builder(applicationContext, DOWNLOAD_CHANNEL_ID)
            .setContentTitle(texts.downloading)
            .setSmallIcon(android.R.drawable.stat_sys_download)
    }
}