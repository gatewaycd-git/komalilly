// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskData.DeleteBook
import snd.komelia.offline.tasks.model.TaskData.DeleteBookFiles
import snd.komelia.offline.tasks.model.TaskData.DeleteLibrary
import snd.komelia.offline.tasks.model.TaskData.DeleteSeries
import snd.komelia.offline.tasks.model.TaskData.DownloadSeries

/** A background task that failed, so the app can tell the user (it used to go to the offline log only). */
class TaskFailure(val task: TaskData, val error: Exception) {
    /**
     * Whether the user asked for this and should hear that it failed: a series download (e.g. the server was down
     * while listing its books) or a delete. Housekeeping (series details, cancelled downloads) stays in the log.
     */
    val concernsTheUser: Boolean
        get() = when (task) {
            is DownloadSeries, is DeleteBook, is DeleteSeries, is DeleteLibrary, is DeleteBookFiles -> true
            else -> false
        }
}
