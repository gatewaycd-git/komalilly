// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.offline.downloads

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.sync.DownloadFolderException
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadError
import snd.komelia.offline.tasks.OfflineTaskEmitter
import snd.komelia.offline.tasks.model.TaskData.DownloadBook
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komelia.offline.tasks.repository.OfflineTasksRepository
import snd.komelia.ui.fake
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookId
import snd.komga.client.sse.KomgaEvent
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** "Keep next downloaded" asks for the next books after each bit of reading. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeepNextDownloaderTest {
    private val asked = mutableListOf<String>()
    private val events = MutableSharedFlow<DownloadEvent>()

    /** Counts up for each time something was read. */
    private val read = MutableStateFlow(0)

    private fun TestScope.start() {
        KeepNextDownloader(
            settings = fake<OfflineSettingsRepository> { method, _ ->
                if (method.name == "getKeepNextEnabled") flowOf(true) else flowOf(mapOf("s1" to 1))
            },
            bookApi = fake<KomgaBookApi> { _, args ->
                suspending(args) { TestData.page(listOf(TestData.book("b1"), TestData.book("b2"))) }
            },
            taskEmitter = OfflineTaskEmitter(
                tasksRepository = fake<OfflineTasksRepository> { _, args ->
                    asked += ((args[0] as TaskEntry).task as DownloadBook).bookId.value
                },
                tasksFlow = MutableSharedFlow(extraBufferCapacity = 10),
            ),
            downloadEvents = events,
            komgaEvents = MutableSharedFlow<KomgaEvent>(),
            dataSource = read,
            isOnline = { true },
            scope = backgroundScope,
            time = testTimeSource,
        )
        advanceTimeBy(10.seconds)
    }

    private fun TestScope.readOn() {
        read.value++
        advanceTimeBy(10.seconds)
    }

    @Test
    fun `a book this device can't take is left alone for an hour`() = runTest {
        start()
        assertEquals(listOf("b1"), asked)

        events.emit(BookDownloadError(KomgaBookId("b1"), DownloadFolderException(IOException("the card is out"))))
        runCurrent()
        repeat(3) { readOn() }
        assertEquals(listOf("b1"), asked, "not asked for again with each page")

        advanceTimeBy(60.minutes)
        readOn()
        assertEquals(listOf("b1", "b1"), asked)
    }

    @Test
    fun `one the server didn't answer for is asked for again as before`() = runTest {
        start()
        events.emit(BookDownloadError(KomgaBookId("b1"), IOException("Connection refused")))
        runCurrent()
        readOn()
        assertEquals(listOf("b1", "b1"), asked)
    }
}
