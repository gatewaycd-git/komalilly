// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.test.runTest
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.local.LocalFolderAccess
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

/** Downloaded books deleted or moved with another app, on real files. */
class MissingDownloadsTest {
    private val root = createTempDirectory("downloads").toFile()
    private val local = KomgaLibraryId("local")
    private val books = listOf(book("a1", "A"), book("a2", "A"), book("b1", "B"), book("l1", "L", local))
    private val forgotten = mutableListOf<String>()
    private val listed = mutableListOf<String>()
    private val time = TestTimeSource()
    private val files = DownloadFiles(LocalFolderAccess())
    private val downloads = MissingDownloads(
        downloaded = { books.filter { it.id.value !in forgotten } },
        localLibraries = { setOf(local) },
        files = object : MissingDownloads.Files by files {
            override suspend fun filesIn(folder: String): Set<String> {
                listed += File(folder).name
                return files.filesIn(folder)
            }
        },
        forget = { forgotten += it.value },
        time = time,
    )

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun file(id: String) = books.first { it.id.value == id }.fileDownloadPath.file

    private suspend fun missing() = downloads.look().map { it.id.value }

    @Test
    fun `a deleted file and a deleted folder are noticed, a local library's are not`() = runTest {
        assertEquals(emptyList(), missing())
        time += 2.minutes
        file("a1").delete()
        file("b1").parentFile.deleteRecursively()
        file("l1").delete()
        assertEquals(listOf("a1", "b1"), missing())
    }

    @Test
    fun `an old copy left aside by an app that was ended while replacing it is the book again`() = runTest {
        val book = file("a1")
        val content = book.readText()
        val aside = File(book.path + REPLACED_DOWNLOAD_SUFFIX)
        assertTrue(book.renameTo(aside))
        file("a2").delete()

        assertEquals(listOf("a2"), missing())
        assertEquals(content, book.readText())
        assertFalse(aside.exists())
    }

    @Test
    fun `one put back is found at the next look, and only the missing ones' folders are looked in`() = runTest {
        file("b1").delete()
        assertEquals(listOf("b1"), missing())
        assertEquals(listOf("A", "B"), listed.distinct())
        listed.clear()
        file("b1").writeText("back")
        assertEquals(emptyList(), missing())
        assertEquals(listOf("B"), listed)
    }

    @Test
    fun `all are gone through again after a while, not each time`() = runTest {
        missing()
        file("a2").delete()
        assertEquals(emptyList(), missing())
        time += 2.minutes
        assertEquals(listOf("a2"), missing())
    }

    @Test
    fun `taking off the list touches no file, and leaves one that is back`() = runTest {
        file("a1").delete()
        file("a2").delete()
        val gone = downloads.look()
        file("a2").writeText("back")
        downloads.takeOffTheList(gone)
        assertEquals(listOf("a1"), forgotten)
        assertEquals("back", file("a2").readText())
        assertTrue(file("b1").exists())
    }

    private fun book(id: String, folder: String, library: KomgaLibraryId = KomgaLibraryId("komga")): OfflineBook {
        val file = File(root, "$folder/$id.cbz")
        file.parentFile.mkdirs()
        file.writeText(id)
        val now = Clock.System.now()
        return OfflineBook(
            id = KomgaBookId(id), seriesId = KomgaSeriesId(folder), libraryId = library, name = id, number = 1,
            deleted = false, fileHash = "", oneshot = false, url = id, size = "1 B", sizeBytes = 1, created = now,
            lastModified = now, remoteFileLastModified = now, localFileLastModified = now, remoteUnavailable = false,
            fileDownloadPath = PlatformFile(file),
        )
    }
}
