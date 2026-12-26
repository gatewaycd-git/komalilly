// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import snd.komelia.offline.sync.model.LoggedEvent
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import snd.komelia.offline.sync.model.OfflineLogEntry.Companion.logError
import snd.komelia.offline.sync.repository.LogJournalRepository
import snd.komelia.offline.tasks.model.TaskAddedEvent
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komelia.offline.tasks.repository.OfflineTasksRepository
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.offline.tasks.TaskProcessor")

private typealias JobId = Int

@OptIn(ExperimentalAtomicApi::class)
class TaskProcessor(
    private val tasksRepository: OfflineTasksRepository,
    private val taskHandler: TaskHandler,
    private val taskAddedEvents: SharedFlow<TaskAddedEvent>,
    private val logJournalRepository: LogJournalRepository,
    /** fork: tasks that failed, for the app to show (see [TaskFailure]) */
    private val taskFailures: MutableSharedFlow<TaskFailure>? = null,
    /** How long until the queue is looked at again, when its database couldn't be read or written. */
    private val retryAfter: Duration = 30.seconds,
) {

    private val processorScope = CoroutineScope(
        Dispatchers.Default +
                SupervisorJob() +
                CoroutineName("TaskProcessor")
    )
    private val managementScope = CoroutineScope(
        Dispatchers.Default.limitedParallelism(1) +
                SupervisorJob() +
                CoroutineName("TaskDispatcher")
    )
    private val taskFinishedEvents = MutableSharedFlow<JobId>(extraBufferCapacity = Int.MAX_VALUE)

    private val jobCounter = AtomicInt(0)
    private val jobs = mutableMapOf<JobId, Job>()
    private val mutex = Mutex()

    /** Only touched in [managementScope], which does one thing at a time. */
    private var retry: Job? = null

    fun initialize() {
        managementScope.launch {
            // fork (24 Dec): the queue goes on though its database couldn't be read just now (the device full, say):
            // that ended it until the app's next start
            while (!attempt { resetUnfinished() }) delay(retryAfter)
            taskAddedEvents.onEach { processAvailableTasks() }.launchIn(managementScope)
            taskFinishedEvents.onEach { onTaskFinish(it) }.launchIn(managementScope)
            processAvailableTasks()
        }
    }

    private suspend fun resetUnfinished() {
        val disowned = tasksRepository.resetAllRunning()
        if (disowned > 0) {
            logger.info { "Reset $disowned tasks that were not finished" }
        }
    }

    /** Whether [step] could be done. What kept it from it is in the logs. */
    private suspend fun attempt(step: suspend () -> Unit): Boolean = try {
        step()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.error(e) { "The queue of tasks can't be read or written" }
        false
    }

    private suspend fun processTask(jobId: Int, task: TaskEntry) {
        try {
            taskHandler.handleTask(task)
            attempt { tasksRepository.delete(task.uniqueName) }
        } catch (e: CancellationException) {
            // fork (24 Dec): cancelled by the user, which is no failure. It was still in the queue, as nothing more can
            // be waited for in a cancelled job, and so began again at the app's next start
            if (currentCoroutineContext().isActive) onFailure(task, e)
            else withContext(NonCancellable) { attempt { tasksRepository.delete(task.uniqueName) } }
            throw e
        } catch (e: Exception) {
            onFailure(task, e)
            taskFailures?.emit(TaskFailure(task.task, e))
        } catch (e: Error) {
            // fork (24 Dec): out of memory, a library that can't be loaded: it stayed in the queue as running, and
            // nobody was told
            onFailure(task, e)
            taskFailures?.emit(TaskFailure(task.task, IllegalStateException(e.toString(), e)))
        } finally {
            taskFinishedEvents.emit(jobId)
        }
    }

    private suspend fun onFailure(task: TaskEntry, error: Throwable) {
        logger.catching(error)
        attempt { logJournalRepository.logError(error, LoggedEvent.TASK_FAILED) }
        attempt { tasksRepository.delete(task.uniqueName) }
    }

    private suspend fun onTaskFinish(jobId: JobId) {
        mutex.withLock { jobs.remove(jobId) }
        processAvailableTasks()
    }

    private suspend fun processAvailableTasks() {
        if (attempt { startAvailableTasks() }) return
        retry?.cancel()
        retry = managementScope.launch {
            delay(retryAfter)
            processAvailableTasks()
        }
    }

    private suspend fun startAvailableTasks() {
        mutex.withLock {
            do {
                val task = tasksRepository.takeNew()
                if (task != null) {
                    val jobId = jobCounter.incrementAndFetch()
                    val job = processorScope.launch { processTask(jobId, task) }
                    jobs[jobId] = job
                }
            } while (task != null)
        }
    }
}