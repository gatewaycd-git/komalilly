// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.error

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.download_notification_channel
import androidx.compose.runtime.Composable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_book_import_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_book_not_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_book_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_library_import_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_library_not_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_library_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_not_downloaded
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_progress_not_sent
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_progress_sent
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_series_books_import_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_series_import_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_series_not_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_series_updated
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_sync_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_log_task_failed
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.start_no_answer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.window_error
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.window_logs
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.sync.model.LoggedEvent

/** The words of an entry in the log of downloads and syncing. */
suspend fun loggedText(event: LoggedEvent, name: String): String = when (val text = textOf(event)) {
    Res.string.offline_log_sync_failed, Res.string.offline_log_task_failed -> getString(text)
    else -> getString(text, name)
}

private fun textOf(event: LoggedEvent) = when (event) {
    LoggedEvent.DOWNLOADED -> Res.string.offline_log_downloaded
    LoggedEvent.NOT_DOWNLOADED -> Res.string.offline_log_not_downloaded
    LoggedEvent.BOOK_UPDATED -> Res.string.offline_log_book_updated
    LoggedEvent.BOOK_NOT_UPDATED -> Res.string.offline_log_book_not_updated
    LoggedEvent.LIBRARY_UPDATED -> Res.string.offline_log_library_updated
    LoggedEvent.LIBRARY_NOT_UPDATED -> Res.string.offline_log_library_not_updated
    LoggedEvent.SERIES_UPDATED -> Res.string.offline_log_series_updated
    LoggedEvent.SERIES_NOT_UPDATED -> Res.string.offline_log_series_not_updated
    LoggedEvent.PROGRESS_SENT -> Res.string.offline_log_progress_sent
    LoggedEvent.PROGRESS_NOT_SENT -> Res.string.offline_log_progress_not_sent
    LoggedEvent.SYNC_FAILED -> Res.string.offline_log_sync_failed
    LoggedEvent.LIBRARY_IMPORT_FAILED -> Res.string.offline_log_library_import_failed
    LoggedEvent.SERIES_IMPORT_FAILED -> Res.string.offline_log_series_import_failed
    LoggedEvent.BOOK_IMPORT_FAILED -> Res.string.offline_log_book_import_failed
    LoggedEvent.SERIES_BOOKS_IMPORT_FAILED -> Res.string.offline_log_series_books_import_failed
    LoggedEvent.TASK_FAILED -> Res.string.offline_log_task_failed
}

@Composable
fun logsWindowTitle() = stringResource(Res.string.window_logs)

@Composable
fun errorWindowTitle() = stringResource(Res.string.window_error)

/** On a computer: another copy of the app has the files and doesn't answer. */
suspend fun runningButSilentText() = getString(Res.string.start_no_answer)

/** The name of the downloads' notifications on Android's own page for them. */
suspend fun downloadsChannelName(): String = getString(Res.string.download_notification_channel)
