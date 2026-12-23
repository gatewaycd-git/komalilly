// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.tasks

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.offline.sync.DownloadNotDeletedException
import snd.komelia.offline.tasks.model.TaskData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** What the user hears of background tasks that failed. */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskFailureTest {
    private fun notDeleted(name: String, isOutOfReach: Boolean = false) = TaskFailure(
        TaskData.DeleteBookFiles(PlatformFile(File(name))), DownloadNotDeletedException(listOf(name), isOutOfReach),
    )

    @Test
    fun `the files of a series that couldn't be deleted are told of together`() = runTest {
        val failures = MutableSharedFlow<TaskFailure>()
        val told = mutableListOf<String?>()
        backgroundScope.launch { failures.toTheUser().collect { told += it.message } }
        runCurrent()

        for (number in 1..5) {
            failures.emit(notDeleted("$number.cbz"))
            advanceTimeBy(1.seconds)
        }
        assertEquals(emptyList(), told, "more may come")
        advanceTimeBy(3.seconds)
        assertEquals(
            listOf<String?>(
                "5 files couldn't be deleted and are still in your download folder. “1.cbz”, “2.cbz”, “3.cbz”, …"
            ),
            told,
        )

        failures.emit(notDeleted("6.cbz"))
        failures.emit(notDeleted("7.cbz", isOutOfReach = true))
        advanceTimeBy(3.seconds)
        assertEquals(
            listOf<String?>(
                "“6.cbz” couldn't be deleted and is still in your download folder.",
                "“7.cbz” couldn't be deleted, as the download folder can't be reached right now.",
            ),
            told.drop(1),
        )
    }

    @Test
    fun `other failures are told at once, and housekeeping not at all`() = runTest {
        val failures = MutableSharedFlow<TaskFailure>()
        val told = mutableListOf<String?>()
        backgroundScope.launch { failures.toTheUser().collect { told += it.message } }
        runCurrent()

        failures.emit(TaskFailure(TaskData.DownloadBookCancel(KomgaBookId("b")), Exception("housekeeping")))
        failures.emit(TaskFailure(TaskData.DownloadSeries(KomgaSeriesId("s")), Exception("series")))
        runCurrent()
        assertEquals(listOf<String?>("series"), told)
    }
}
