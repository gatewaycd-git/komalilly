// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import snd.komelia.offline.sync.DownloadNotDeletedException
import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskData.DeleteBook
import snd.komelia.offline.tasks.model.TaskData.DeleteBookFiles
import snd.komelia.offline.tasks.model.TaskData.DeleteLibrary
import snd.komelia.offline.tasks.model.TaskData.DeleteSeries
import snd.komelia.offline.tasks.model.TaskData.DownloadSeries
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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

/**
 * fork (23 Dec): what the user is told of these failures. The files of a series are deleted one by one: those that
 * couldn't be are told of together, once no other came for [quiet].
 */
fun Flow<TaskFailure>.toTheUser(quiet: Duration = 2.seconds): Flow<Exception> = channelFlow {
    val mutex = Mutex()
    val left = mutableListOf<DownloadNotDeletedException>()
    var telling: Job? = null
    collect { failure ->
        val error = failure.error
        if (!failure.concernsTheUser) return@collect
        if (error !is DownloadNotDeletedException) return@collect send(error)
        mutex.withLock { left += error }
        telling?.cancel()
        telling = launch {
            delay(quiet)
            val all = mutex.withLock { left.toList().also { left.clear() } }
            for ((isOutOfReach, some) in all.groupBy { it.isOutOfReach })
                send(DownloadNotDeletedException(some.flatMap { it.names }.distinct(), isOutOfReach))
        }
    }
}
