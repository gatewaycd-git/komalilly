// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.descriptors.elementNames
import snd.komelia.db.KomeliaDatabase
import snd.komelia.offline.model.BookMetadataPatchCapability
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.tasks.model.TaskAddedEvent
import snd.komelia.offline.tasks.OfflineTaskEmitter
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
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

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

    /** Of a newer version, say, after going back to this one: it came first, and nothing after it was ever done. */
    @Test
    fun oneThatCannotBeReadHoldsUpNothing() = runBlocking {
        queue.save(TaskEntry(TaskData.DeleteBook(book), priority = HIGH_PRIORITY))
        queue.save(TaskEntry(TaskData.DownloadBook(book)))
        close()
        DriverManager.getConnection("jdbc:sqlite:${databaseFile()}").use { connection ->
            val changed = connection.createStatement()
                .executeUpdate("UPDATE TASK SET task = '{\"type\":\"Unheard of\"}' WHERE priority = $HIGH_PRIORITY")
            assertEquals(1, changed)
        }
        open()

        assertEquals<TaskData?>(TaskData.DownloadBook(book), queue.takeNew()?.task)
        assertNull(queue.takeNew())
        // kept, for a version that knows it, and tried once at each start
        assertEquals(2, queue.resetAllRunning())
    }

    private fun databaseFile() = folder.root.walk().filter { it.extension in setOf("sqlite", "db") }
        .single { file ->
            DriverManager.getConnection("jdbc:sqlite:$file").use { connection ->
                connection.metaData.getTables(null, null, "TASK", null).next()
            }
        }

    @Test
    fun whatTheAppAsksForIsWhatIsQueued() = runBlocking {
        val asked = MutableSharedFlow<TaskAddedEvent>(extraBufferCapacity = 64)
        val emitter = OfflineTaskEmitter(queue, asked)
        val file = PlatformFile(File("a folder", "Élan 1 %.cbz"))
        with(emitter) {
            scanLibrary(library, scanDeep = true)
            emptyTrash(library)
            refreshSeriesMetadata(series)
            aggregateSeriesMetadata(series)
            deleteBook(book)
            deleteBookFiles(file)
            deleteSeries(series)
            deleteLibrary(library)
            downloadBook(book)
            downloadSeries(series)
            cancelBookDownload(book)
        }
        val taken = generateSequence { runBlocking { queue.takeNew() } }.map { it.task }.toSet()
        assertEquals(tasks.filterNot { it is TaskData.RefreshBookMetadata }.toSet(), taken)
    }

    /** The user's own files: not even asked for, whatever goes wrong later. */
    @Test
    fun aLocalLibrarysFilesAreNeverAskedToBeDeleted() = runBlocking {
        val local = File(folder.root, "My comics")
        val libraries = object : LocalLibraryRepository by ExposedLocalLibraryRepository(database.offline) {
            val mine = LocalLibrary(library, local.path, Instant.fromEpochSeconds(0))
            override suspend fun find(libraryId: KomgaLibraryId) = mine.takeIf { it.libraryId == libraryId }
            override suspend fun findAll() = listOf(mine)
        }
        val emitter = OfflineTaskEmitter(queue, MutableSharedFlow(extraBufferCapacity = 8), libraries)

        emitter.deleteBookFiles(PlatformFile(File(local, "One/1.cbz")))
        emitter.deleteBookFiles(PlatformFile(File(folder.root, "elsewhere/1.cbz")), libraryId = library)
        assertNull(queue.takeNew(), "in its folder, and one of its books wherever it lies")

        val download = PlatformFile(File(folder.root, "downloads/1.cbz"))
        emitter.deleteBookFiles(download, libraryId = KomgaLibraryId("komga's"))
        assertEquals<TaskData?>(TaskData.DeleteBookFiles(download), queue.takeNew()?.task)
    }
}
