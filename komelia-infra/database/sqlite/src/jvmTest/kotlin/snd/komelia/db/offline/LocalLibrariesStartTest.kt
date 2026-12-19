// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.offline.library.actions.LibraryDeleteAction
import snd.komelia.offline.local.ArchivePasswords
import snd.komelia.offline.local.LocalArchiveReader
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.local.LocalLibraries
import snd.komelia.offline.local.LocalLibraryScanner
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.repository.LocalLibraryRepository
import java.io.File
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The first look at the local libraries starts as the app does: it may run before the constructor has finished (seen
 * 19 Dec on Linux). Here it runs at once, on the constructor's own thread, the earliest it ever can.
 */
class LocalLibrariesStartTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val folder: File = createTempDirectory("komalilly-start").toFile()

    @AfterTest
    fun cleanup() {
        env.close()
        folder.deleteRecursively()
    }

    @Test
    fun theFirstLookAtStartFindsEveryLibraryWithItsName() {
        val row = LocalDevice.newLibrary("Poppy", folder.path)
        runBlocking {
            repos.libraryRepository.save(row)
            repos.localLibraryRepository.save(LocalLibrary(row.id, folder.path, Instant.fromEpochMilliseconds(0)))
        }
        val faults = Collections.synchronizedList(mutableListOf<Throwable>())
        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, e -> faults += e },
        )
        // its list already at hand, as a quick database gives it: nothing to wait for before the constructor is done
        val all = runBlocking { repos.localLibraryRepository.findAll() }
        val quick = object : LocalLibraryRepository by repos.localLibraryRepository {
            override suspend fun findAll() = all
            override suspend fun findAllGroups() = emptyList<LocalLibraryGroup>()
        }
        val access = LocalFolderAccess()
        val libraries = LocalLibraries(
            access = access,
            localLibraries = quick,
            libraries = repos.libraryRepository,
            series = repos.seriesRepository,
            books = repos.bookRepository,
            scanner = LocalLibraryScanner(
                access, LocalArchiveReader(), null, null, repos.seriesRepository, repos.seriesMetadataRepository,
                repos.bookMetadataAggregationRepository, repos.bookRepository, repos.bookMetadataRepository,
                repos.mediaRepository, repos.thumbnailBookRepository, repos.readProgressRepository,
                aggregateSeries = {},
            ),
            libraryDelete = env.offline.actions.get<LibraryDeleteAction>(),
            passwords = ArchivePasswords(),
            media = repos.mediaRepository,
            downloadsDirectory = flowOf(PlatformFile(folder.resolve("downloads"))),
            events = MutableSharedFlow(),
            scope = scope,
        )
        // the look goes on on the database's thread: wait for it (before the fix it never came)
        val looks = runBlocking { withTimeoutOrNull(5.seconds) { libraries.looks.first { it.isNotEmpty() } } }
        assertEquals(emptyList(), faults.toList())
        assertEquals(setOf(row.id), libraries.libraryIds.value)
        assertEquals("Poppy", looks?.get(row.id)?.ownerName)
    }
}
