// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import snd.komelia.offline.action.OfflineActions
import snd.komelia.offline.sync.PlatformDownloadManager
import snd.komelia.offline.tasks.model.TaskAddedEvent
import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komelia.offline.tasks.repository.OfflineTasksRepository
import snd.komga.client.book.KomgaBookId
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The queue goes on, whatever a task or its database does. */
class TaskProcessorTest {
    private val tasks = List(3) { TaskEntry(TaskData.DownloadBookCancel(KomgaBookId("b$it"))) }
    private val done = ConcurrentLinkedQueue<String>()
    private val failures = MutableSharedFlow<TaskFailure>(extraBufferCapacity = 10, replay = 10)

    private inline fun <reified T> unused(): T = Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java),
    ) { _, method, _ -> error("not expected: ${method.name}") } as T

    /** In memory. [down]: how often taking a task out fails before it works. */
    private class Queue(tasks: List<TaskEntry>, private var down: Int) : OfflineTasksRepository {
        private val waiting = ArrayDeque(tasks)
        val kept = ConcurrentLinkedQueue(tasks.map { it.uniqueName })

        override suspend fun takeNew(): TaskEntry? {
            if (down-- > 0) throw IOException("database or disk is full")
            return waiting.removeFirstOrNull()
        }

        override suspend fun save(entry: TaskEntry) = error("not expected")
        override suspend fun save(tasks: Collection<TaskEntry>) = error("not expected")
        override suspend fun resetAllRunning() = 0
        override suspend fun delete(taskId: String) {
            kept.remove(taskId)
        }
    }

    private fun start(queue: OfflineTasksRepository, onTask: (String) -> Unit) {
        val downloads = object : PlatformDownloadManager {
            override suspend fun launchBookDownload(bookId: KomgaBookId) = error("not expected")
            override suspend fun cancelBookDownload(bookId: KomgaBookId) {
                onTask(bookId.value)
                done += bookId.value
            }
        }
        val added = MutableSharedFlow<TaskAddedEvent>()
        val handler = TaskHandler(
            OfflineActions(emptyList()), unused(), OfflineTaskEmitter(queue, added), downloads,
            { error("not expected") }, unused(),
        )
        TaskProcessor(queue, handler, added, unused(), failures, retryAfter = 50.milliseconds).initialize()
    }

    private suspend fun eventually(what: String, isSo: () -> Boolean) = withTimeout(10.seconds) {
        while (!isSo()) delay(20)
        assertEquals(true, isSo(), what)
    }

    @Test
    fun `a queue that can't be read is looked at again by itself`() = runBlocking {
        val queue = Queue(tasks, down = 2)
        start(queue) {}
        eventually("all done") { done.size == 3 && queue.kept.isEmpty() }
    }

    @Test
    fun `a task that runs out of memory is told of, and leaves the queue`() = runBlocking {
        val queue = Queue(tasks, down = 0)
        val told = async { withTimeout(10.seconds) { failures.first() } }
        start(queue) { if (it == "b1") throw OutOfMemoryError("too big") }
        eventually("none left") { done.size == 2 && queue.kept.isEmpty() }
        assertEquals(TaskData.DownloadBookCancel(KomgaBookId("b1")), told.await().task)
    }
}
