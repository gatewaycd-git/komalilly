// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryStatus
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** Local libraries in the real offline database (migration V12) and the guard that keeps their files safe. */
class LocalLibraryIntegrationTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val folders: File = createTempDirectory("komalilly-local-folder").toFile()

    @AfterTest
    fun cleanup() {
        env.close()
        folders.deleteRecursively()
    }

    private suspend fun addLocalLibrary(name: String, folder: File): LocalLibrary {
        // the app's start-up scan, if still running, would scan these too and change them under the test (CI 275)
        env.offline.startupScan?.join()
        val library = LocalDevice.newLibrary(name, folder.path)
        repos.libraryRepository.save(library)
        val local = LocalLibrary(library.id, folder.path, Instant.fromEpochMilliseconds(1_000))
        repos.localLibraryRepository.save(local)
        return local
    }

    @Test
    fun theThisDeviceServerAndUserExist() = runBlocking {
        val server = assertNotNull(repos.mediaServerRepository.find(LocalDevice.SERVER_ID))
        assertEquals(LocalDevice.SERVER_URL, server.url)
        val user = assertNotNull(repos.userRepository.find(LocalDevice.USER_ID))
        assertEquals(LocalDevice.SERVER_ID, user.serverId)
    }

    @Test
    fun localLibrariesAreSavedFoundAndRemoved() = runBlocking {
        val comics = addLocalLibrary("Comics", folders.resolve("Comics").apply { mkdirs() })
        val manga = addLocalLibrary("Manga", folders.resolve("Manga").apply { mkdirs() })

        assertEquals(comics, repos.localLibraryRepository.find(comics.libraryId))
        assertEquals(manga, repos.localLibraryRepository.findByFolder(manga.folder))
        assertEquals(setOf(comics, manga), repos.localLibraryRepository.findAll().toSet())
        assertEquals(
            setOf("Comics", "Manga"),
            repos.libraryRepository.findAllByMediaServer(LocalDevice.SERVER_ID).map { it.name }.toSet()
        )

        val scanned = comics.copy(
            lastScanDate = Instant.fromEpochMilliseconds(5_000),
            status = LocalLibraryStatus.UNREACHABLE,
        )
        repos.localLibraryRepository.save(scanned)
        assertEquals(scanned, repos.localLibraryRepository.find(comics.libraryId))

        repos.localLibraryRepository.delete(comics.libraryId)
        assertNull(repos.localLibraryRepository.find(comics.libraryId))
        assertEquals(listOf(manga), repos.localLibraryRepository.findAll())
    }

    @Test
    fun aFileInALocalLibraryIsNeverDeletedButADownloadIs() = runBlocking {
        val folder = folders.resolve("Comics").apply { mkdirs() }
        addLocalLibrary("Comics", folder)
        val ownFile = folder.resolve("Bone").resolve("Bone 01.cbz").apply { parentFile.mkdirs(); writeText("mine") }
        val download = env.downloads.resolve("server/Comics/Saga/1.cbz").apply { parentFile.mkdirs(); writeText("dl") }

        // the local file's task goes first (higher priority), so it has been handled by the time the download is gone
        env.offline.taskEmitter.deleteBookFiles(PlatformFile(ownFile), priority = 10)
        env.offline.taskEmitter.deleteBookFiles(PlatformFile(download), priority = 1)

        env.eventually("the download is deleted") { !download.exists() }
        delay(500.milliseconds)
        assertTrue(ownFile.exists(), "a book file in a local library must never be deleted")
        assertTrue(ownFile.parentFile.exists(), "nor its folder")
        assertEquals("mine", ownFile.readText())
    }
}
