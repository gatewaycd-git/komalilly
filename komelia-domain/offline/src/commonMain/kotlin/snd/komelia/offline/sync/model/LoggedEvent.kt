// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync.model

import kotlin.concurrent.Volatile

/** fork (1.1): what the log of downloads and syncing tells of; the app has the words. */
enum class LoggedEvent {
    DOWNLOADED,
    NOT_DOWNLOADED,
    BOOK_UPDATED,
    BOOK_NOT_UPDATED,
    LIBRARY_UPDATED,
    LIBRARY_NOT_UPDATED,
    SERIES_UPDATED,
    SERIES_NOT_UPDATED,
    PROGRESS_SENT,
    PROGRESS_NOT_SENT,
    SYNC_FAILED,
    LIBRARY_IMPORT_FAILED,
    SERIES_IMPORT_FAILED,
    BOOK_IMPORT_FAILED,
    SERIES_BOOKS_IMPORT_FAILED,
    TASK_FAILED;

    companion object {
        /** An entry is written in the language of its time. Set once, as the app starts. */
        @Volatile
        var words: suspend (event: LoggedEvent, name: String) -> String = { event, name -> "$event $name".trim() }
    }
}
