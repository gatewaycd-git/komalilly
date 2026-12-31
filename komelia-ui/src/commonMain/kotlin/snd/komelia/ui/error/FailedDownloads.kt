// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import org.jetbrains.compose.resources.getPluralString
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_failed_named
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_failed_several
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.downloads_failed_unnamed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadError
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Books that couldn't be downloaded for the same reason; [titles] has null for one the server never told of. */
internal class FailedDownloads(val titles: List<String?>, val error: Throwable)

/** Whether the server's own check already tells the user of this, in the bar with what to do about it. */
fun isToldByServerCheck(error: Throwable): Boolean = errorKind(error) in TOLD_BY_SERVER_CHECK

private val TOLD_BY_SERVER_CHECK =
    setOf(ErrorKind.NO_ANSWER, ErrorKind.CERTIFICATE, ErrorKind.SIGN_IN_REFUSED, ErrorKind.SIGN_IN_PAGE)

/**
 * fork (23 Dec): the downloads that failed for good, for a notice (only the Downloads page said so). A series' books
 * fail one after the other: those with the same reason are told of together, once no other came for [quiet].
 */
internal fun Flow<DownloadEvent>.failedDownloads(quiet: Duration = 2.seconds): Flow<FailedDownloads> = channelFlow {
    val mutex = Mutex()
    val failed = mutableMapOf<Any, BookDownloadError>()
    var telling: Job? = null
    collect { event ->
        if (event !is BookDownloadError || event.willRetry || event.error is CancellationException) return@collect
        mutex.withLock { failed[event.bookId] = event }
        telling?.cancel()
        telling = launch {
            delay(quiet)
            val all = mutex.withLock { failed.values.toList().also { failed.clear() } }
            for (some in all.groupBy { it.error.reason() }.values)
                send(FailedDownloads(some.map { it.book?.metadata?.title }, some.first().error))
        }
    }
}

/** What makes two errors read the same. */
private fun Throwable.reason(): Pair<ErrorKind, String?> {
    val kind = errorKind(this)
    return kind to message.takeIf { kind == ErrorKind.OWN_WORDS }
}

/** Gives a notice for the downloads that fail from now on, as long as [scope] lasts. */
fun Flow<DownloadEvent>.tellFailuresIn(notifications: AppNotifications, scope: CoroutineScope): Job =
    failedDownloads().onEach { notifications.tellOf(it) }.launchIn(scope)

internal suspend fun AppNotifications.tellOf(failed: FailedDownloads) {
    if (isToldByServerCheck(failed.error)) return addErrorNotification(failed.error)
    val why = plainErrorText(failed.error)
    val title = failed.titles.singleOrNull()
    val words = when {
        failed.titles.size > 1 -> failed.titles.size.let {
            getPluralString(Res.plurals.downloads_failed_several, it, it, why)
        }
        title != null -> getString(Res.string.downloads_failed_named, title, why)
        else -> getString(Res.string.downloads_failed_unnamed, why)
    }
    add(AppNotification.Error(words))
}
