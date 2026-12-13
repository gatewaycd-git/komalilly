// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.book.actions.BookDeleteAction
import snd.komelia.offline.local.LocalDevice
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.LocalSidecars
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookId
import snd.komga.client.user.KomgaUserId
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Downloaded Komga books get the same metadata files as local libraries, so the download folder, added as a local
 * library (after a reinstall, say), shows Komga's titles and the reading progress instead of names made from files.
 */
class DownloadSidecarsTest {
    private val env = OfflineTestEnvironment()
    private val komga = env.komga
    private val writer = assertNotNull(env.offline.downloadSidecars)
    private val elsewhere: File = createTempDirectory("komalilly-moved-downloads").toFile()

    private val comics = komga.library("lib1", "Comics")
    private val saga = komga.series("ser1", comics, "Saga")
    private val volume1 = komga.book("b1", saga, 1).apply { pageRead = 2 }
    private val volume2 = komga.book("b2", saga, 2)

    private val serverFolder = "127.0.0.1_${komga.url.substringAfterLast(':')}"
    private val libraryFolder = "$serverFolder/Comics [lib1]"
    private val sagaFolder = "$libraryFolder/Saga [ser1]"

    @AfterTest
    fun cleanup() {
        env.close()
        elsewhere.deleteRecursively()
    }

    private fun download(vararg books: FakeKomga.Book) = runBlocking {
        books.forEach { env.offline.downloadService.downloadBook(KomgaBookId(it.id)).toList() }
        // signed in as the user the download saved
        env.repositories.offlineSettingsRepository.putUserId(KomgaUserId(FakeKomga.USER_ID))
        books.forEach { writer.writeBook(KomgaBookId(it.id)) }
    }

    private fun file(path: String) = env.downloads.resolve("$sagaFolder/${LocalSidecars.FOLDER}/$path")

    @Test
    fun aDownloadGetsKomgasDetailsAndProgressInFiles() {
        download(volume1)

        val book = assertNotNull(LocalSidecars.parseBook(file("Volume 01.cbz.json").readText()))
        assertEquals("Volume 1", book.metadata?.title)
        assertTrue("title" in book.metadata!!.locked)
        assertEquals(2, book.progress?.page)
        assertEquals("b1", book.komga?.bookId)
        assertEquals("ser1", book.komga?.seriesId)

        val series = assertNotNull(LocalSidecars.parseSeries(file("series.json").readText()))
        assertEquals("Saga", series.metadata.title)
        assertEquals("lib1", series.komga?.libraryId)
    }

    @Test
    fun theDownloadFolderAsALocalLibraryShowsKomgasTitlesAndProgress() = runBlocking {
        download(volume1)
        // a reinstall: the downloads are only files in a folder the user kept
        env.downloads.resolve(libraryFolder).copyRecursively(elsewhere.resolve("Comics"))

        val local = env.offline.localLibraries!!
        val added = assertIs<AddResult.Added>(local.add(PlatformFile(elsewhere.resolve("Comics")), "Comics"))
        env.eventually("the scan finishes") {
            env.repositories.localLibraryRepository.find(added.libraryId)?.status == LocalLibraryStatus.READY &&
                local.scans.value.isEmpty() && // so it is before the scan begins, too
                env.repositories.seriesRepository.findAllByLibraryId(added.libraryId).isNotEmpty()
        }
        val series = env.repositories.seriesRepository.findAllByLibraryId(added.libraryId).single()
        val book = env.repositories.bookRepository.findAll(series.id).single()
        // the file is "Volume 01.cbz"; Komga called it "Volume 1"
        assertEquals("Volume 1", env.repositories.bookMetadataRepository.find(book.id)?.title)
        assertEquals(2, env.repositories.readProgressRepository.find(book.id, LocalDevice.USER_ID)?.page)
    }

    @Test
    fun deletingADownloadTakesItsFileAlongAndTheLastOneTheFolder() = runBlocking {
        download(volume1, volume2)
        assertTrue(file("Volume 02.cbz.json").exists())

        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId("b2"))
        env.eventually("the deleted book's metadata file is gone") { !file("Volume 02.cbz.json").exists() }
        assertTrue(file("Volume 01.cbz.json").exists())

        env.offline.actions.get<BookDeleteAction>().execute(KomgaBookId("b1"))
        env.eventually("the downloads folder is empty again") { env.downloads.list()?.isEmpty() == true }
    }

    /** A bare name for its place (never downloaded, or broken data): "beside it" was the folder the app ran in. */
    @Test
    fun aBookWithoutAWholePathGetsNoFilesAnywhere() = runBlocking {
        download(volume1)
        val appsFolder = File("").absoluteFile
        val before = appsFolder.list().orEmpty().toSet()
        val book = assertNotNull(env.repositories.bookRepository.find(KomgaBookId("b1")))
        env.repositories.bookRepository.save(book.copy(fileDownloadPath = PlatformFile("Volume 01.cbz")))
        assertEquals("Volume 01.cbz", env.repositories.bookRepository.find(book.id)?.fileDownloadPath.toString())

        writer.writeBook(book.id)
        writer.writeSeries(book.seriesId)
        writer.writeAll()

        val added = appsFolder.list().orEmpty().toSet() - before
        File(appsFolder, LocalSidecars.FOLDER).takeIf { LocalSidecars.FOLDER in added }?.deleteRecursively()
        assertEquals(emptySet(), added)
    }

    @Test
    fun nothingIsRewrittenWhenNothingChanged() {
        download(volume1)
        val written = file("Volume 01.cbz.json")
        written.setLastModified(1_000)

        runBlocking { writer.writeAll() }

        assertEquals(1_000, written.lastModified())
        assertFalse(file("Volume 01.cbz.json.tmp").exists())
    }
}
