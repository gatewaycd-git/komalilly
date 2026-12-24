// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.descriptors.elementNames
import snd.komelia.db.KomeliaDatabase
import snd.komelia.offline.model.BookMetadataPatchCapability
import snd.komelia.offline.tasks.model.HIGH_PRIORITY
import snd.komelia.offline.tasks.model.LOW_PRIORITY
import snd.komelia.offline.tasks.model.TaskData
import snd.komelia.offline.tasks.model.TaskEntry
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the app has still to do is kept in the database, and is the same when it is taken out again. */
class QueuedTasksTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var database: KomeliaDatabase
    private lateinit var queue: ExposedOfflineTasksRepository

    private val book = KomgaBookId("b1")
    private val series = KomgaSeriesId("s1")
    private val library = KomgaLibraryId("l1")
    private val tasks = listOf(
        TaskData.ScanLibrary(library, scanDeep = true),
        TaskData.EmptyTrash(library),
        TaskData.RefreshBookMetadata(book, BookMetadataPatchCapability.entries.toSet()),
        TaskData.RefreshSeriesMetadata(series),
        TaskData.AggregateSeriesMetadata(series),
        TaskData.DeleteBook(book),
        TaskData.DeleteBookFiles(PlatformFile(File("a folder", "Élan 1 %.cbz"))),
        TaskData.DeleteSeries(series),
        TaskData.DeleteLibrary(library),
        TaskData.DownloadBook(book),
        TaskData.DownloadSeries(series),
        TaskData.DownloadBookCancel(book),
    )

    @BeforeTest
    fun open() {
        database = KomeliaDatabase(folder.root.path)
        queue = ExposedOfflineTasksRepository(database.offline)
    }

    @AfterTest
    fun close() = database.close()

    @Test
    fun everyKindIsKeptAsItWas() = runBlocking {
        // the names it is kept under: a new kind of task has to be added above
        val kinds = TaskData.serializer().descriptor.getElementDescriptor(1).elementNames
        assertEquals(kinds.map { it.substringAfterLast('.') }.toSet(), tasks.map { it::class.simpleName }.toSet())

        queue.save(tasks.map { TaskEntry(it) })
        close()
        open()

        val taken = generateSequence { runBlocking { queue.takeNew() } }.toList()
        assertEquals(tasks.toSet(), taken.map { it.task }.toSet())
        assertEquals(tasks.size, taken.size)
        for (task in taken) queue.delete(task.uniqueName)
        assertEquals(0, queue.resetAllRunning(), "nothing left")
    }

    @Test
    fun theMostUrgentComesFirstAndEachOnce() = runBlocking {
        queue.save(TaskEntry(TaskData.DeleteBook(book), priority = LOW_PRIORITY))
        queue.save(TaskEntry(TaskData.DownloadBook(book)))
        queue.save(TaskEntry(TaskData.DownloadBook(book)))
        queue.save(TaskEntry(TaskData.DownloadBookCancel(book), priority = HIGH_PRIORITY))

        val taken = List(3) { queue.takeNew()?.task }

        val inOrder = listOf(TaskData.DownloadBookCancel(book), TaskData.DownloadBook(book), TaskData.DeleteBook(book))
        assertEquals<List<TaskData?>>(inOrder, taken)
        assertNull(queue.takeNew(), "what was asked for twice is done once")
    }

    @Test
    fun whatWasUnderWayAtTheEndIsTakenUpAgain() = runBlocking {
        queue.save(TaskEntry(TaskData.DownloadBook(book)))
        queue.takeNew()
        assertNull(queue.takeNew())

        assertEquals(1, queue.resetAllRunning())

        assertEquals(TaskData.DownloadBook(book), queue.takeNew()?.task)
    }
}
