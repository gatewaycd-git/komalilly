// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.runBlocking
import kotlin.test.assertIs
import snd.komelia.offline.tasks.TaskFailure
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import snd.komelia.db.KomeliaDatabase
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The download queue: downloads asked for are kept as tasks in the database and worked through in the background
 * (TaskProcessor). One that fails doesn't hold up the rest, and one cut short by the app closing carries on when
 * the app starts again.
 */
class DownloadQueueTest {
    private var env = OfflineTestEnvironment()
    private val komga = env.komga

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1)
    private val volume2 = komga.book("b2", saga, 2)
    private val volume3 = komga.book("b3", saga, 3)

    private val sagaFolder = "127.0.0.1_${komga.url.substringAfterLast(':')}/Comics [lib1]/Saga [ser1]"

    @AfterTest
    fun cleanup() {
        val unhandled = komga.unhandled.toList()
        env.close()
        assertEquals(emptyList(), unhandled, "the app made requests the fake server has no answer for")
    }

    /** Finished book files: not ".part" files in progress, nor the metadata files written beside them. */
    private fun finishedFiles() =
        env.downloadedFiles().filterNot { it.endsWith(".part") || ".komalilly" in it.split('/') }

    private suspend fun errorsLogged() =
        env.repositories.logJournalRepository.findAllByType(OfflineLogEntry.Type.ERROR, 50, 0).content

    @Test
    fun queuedBooksAreAllDownloaded() = runBlocking {
        for (book in listOf(volume1, volume2, volume3)) env.offline.taskEmitter.downloadBook(KomgaBookId(book.id))

        env.eventually("all three are downloaded") { finishedFiles().size == 3 }
        assertEquals(
            listOf("$sagaFolder/Volume 01.cbz", "$sagaFolder/Volume 02.cbz", "$sagaFolder/Volume 03.cbz"),
            finishedFiles(),
        )
        env.eventually("the queue is empty") { env.repositories.tasksRepository.takeNew() == null }
    }

    @Test
    fun aSeriesDownloadThatCannotListItsBooksIsReported() = runBlocking {
        // the server fails while the series' books are being listed (e.g. it went down just then)
        komga.failWith = { path -> if (path == "/api/v1/books/list") 503 else null }
        val failures = mutableListOf<TaskFailure>()
        val watching = launch(Dispatchers.Default) { checkNotNull(env.offline.taskFailures).collect { failures += it } }
        delay(100)

        env.offline.taskEmitter.downloadSeries(KomgaSeriesId(saga.id))

        // used to go to the offline log only, so tapping Download did nothing visible
        env.eventually("the failure is reported") { failures.isNotEmpty() }
        val failure = failures.single()
        assertIs<TaskData.DownloadSeries>(failure.task)
        assertTrue(failure.concernsTheUser)
        assertEquals(emptyList(), finishedFiles())
        watching.cancel()
    }

    @Test
    fun aFailingDownloadDoesNotHoldUpTheOthers() = runBlocking {
        komga.failWith = { path -> if (path == "/api/v1/books/b2/file") 500 else null }

        env.offline.taskEmitter.downloadSeries(KomgaSeriesId(saga.id))

        env.eventually("the other two are downloaded") { finishedFiles().size == 2 }
        env.eventually("the failure is in the offline log") { errorsLogged().isNotEmpty() }
        assertEquals(listOf("$sagaFolder/Volume 01.cbz", "$sagaFolder/Volume 03.cbz"), finishedFiles())
        // nothing half-written is left of the failed one
        env.eventually("no .part file left") { env.downloadedFiles().none { it.endsWith(".part") } }
    }

    @Test
    fun theSameBookQueuedTwiceIsDownloadedOnce() = runBlocking {
        // the second request arrives while the first may still be waiting or running
        env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))
        env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))

        env.eventually("the book is downloaded") { finishedFiles().size == 1 }
        env.eventually("the queue is empty") { env.repositories.tasksRepository.takeNew() == null }
        val fileRequests = komga.requests.count { it == "GET /api/v1/books/b1/file" }
        assertTrue(fileRequests <= 2, "fetched $fileRequests times")
        assertEquals(listOf("$sagaFolder/Volume 01.cbz"), finishedFiles())
    }

    /** Starts downloading [volume1], which goes on until the end of [meanwhile]: its file is held up that long. */
    private suspend fun whileDownloading(meanwhile: suspend () -> Unit) {
        val goOn = CountDownLatch(1)
        val begun = CountDownLatch(1)
        komga.failWith = { path ->
            if (path == "/api/v1/books/b1/file") {
                begun.countDown()
                goOn.await(30, TimeUnit.SECONDS)
            }
            null
        }
        try {
            env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))
            env.eventually("the download has begun") { begun.count == 0L }
            meanwhile()
        } finally {
            goOn.countDown()
        }
    }

    /** Still in the queue: they are begun again when the app starts the next time. */
    private suspend fun leftForTheNextStart() = env.repositories.tasksRepository.resetAllRunning()

    @Test
    fun aCancelledDownloadDoesNotBeginAgainAtTheNextStart() = runBlocking {
        whileDownloading {
            env.offline.taskEmitter.cancelBookDownload(KomgaBookId("b1"))
            delay(1.seconds)
            assertEquals(0, leftForTheNextStart())
        }
        delay(500)
        assertEquals(emptyList(), finishedFiles())
        assertEquals(emptyList(), errorsLogged().map { it.message }, "the user's own wish is no error")
    }

    @Test
    fun aDownloadAskedForAgainWhileItRunsCanStillBeCancelled() = runBlocking {
        whileDownloading {
            env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))
            delay(1.seconds)
            env.offline.taskEmitter.cancelBookDownload(KomgaBookId("b1"))
            delay(1.seconds)
            assertEquals(0, leftForTheNextStart())
        }
        delay(1.seconds)
        assertEquals(emptyList(), finishedFiles())
    }

    @Test
    fun aDownloadAskedForAgainAfterItWasCancelledIsDone() = runBlocking {
        whileDownloading {
            env.offline.taskEmitter.cancelBookDownload(KomgaBookId("b1"))
            delay(200)
            env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))
            delay(1.seconds)
        }
        env.eventually("the book is downloaded") { finishedFiles().size == 1 }
        env.eventually("no .part file left") { env.downloadedFiles().none { it.endsWith(".part") } }
    }

    @Test
    fun aDownloadAskedForAgainWhileItRunsCarriesOnAtTheNextStart() = runBlocking {
        whileDownloading {
            env.offline.taskEmitter.downloadBook(KomgaBookId("b1"))
            delay(1.seconds)
            assertEquals(1, leftForTheNextStart())
        }
        env.eventually("the book is downloaded") { finishedFiles().size == 1 }
    }

    @Test
    fun aDownloadCutShortByTheAppClosingCarriesOnAtTheNextStart() = runBlocking {
        val folder = env.folder
        env.close(keepFiles = true)

        // the app had queued two downloads and was working on one when it was closed (killed, phone restarted)
        KomeliaDatabase(folder.resolve("db").path).let { database ->
            val tasks = ExposedOfflineTasksRepository(database.offline)
            tasks.save(TaskEntry(TaskData.DownloadBook(KomgaBookId("b1"))))
            tasks.save(TaskEntry(TaskData.DownloadBook(KomgaBookId("b2"))))
            assertEquals("DownloadBook_b1", tasks.takeNew()?.uniqueName, "b1 marked as running")
        }

        // the app starts again
        env = OfflineTestEnvironment(folder, komga)

        env.eventually("both downloads finished") { finishedFiles().size == 2 }
        assertEquals(listOf("$sagaFolder/Volume 01.cbz", "$sagaFolder/Volume 02.cbz"), finishedFiles())
    }
}
