// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komga.client.book.KomgaBookSearch
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.library.KomgaLibraryId
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/**
 * Integration-test review item 6 (19 Dec): libraries with awkward file names, as people have them. Each is scanned
 * through to its end, and each book that can be read opens; nothing is removed. What a system can't make (a name that
 * differs only in case on Windows, a symbolic link without the right to make one, a file that can't be read when the
 * tests run as root) is left out there and tested where it can be made: see packaging/test-linux.sh.
 */
class AwkwardNamesTest {
    private val env = OfflineTestEnvironment()
    private val local = env.offline.localLibraries!!
    private val temp: File = createTempDirectory("komalilly-awkward").toFile()
    private val library = temp.resolve("Library").apply { mkdirs() }

    @AfterTest
    fun cleanup() {
        env.close()
        temp.walkBottomUp().forEach { it.setReadable(true); it.setExecutable(true) }
        temp.deleteRecursively()
    }

    private fun cbz(file: File, page: String = file.nameWithoutExtension) {
        // through java.nio: it makes paths past Windows' 260 characters too, as other programs do; java.io can't there
        Files.createDirectories(file.parentFile.toPath())
        ZipOutputStream(Files.newOutputStream(file.toPath())).use { zip ->
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write(page.toByteArray())
            zip.closeEntry()
        }
    }

    private fun addAndScan(): KomgaLibraryId = runBlocking {
        env.offline.startupScan?.join()
        val id = assertIs<AddResult.Added>(local.add(PlatformFile(library), "Library")).libraryId
        env.eventually("the scan finishes", timeout = 60.seconds) {
            val kept = env.repositories.localLibraryRepository.find(id)
            kept?.lastScanDate != null && local.scans.value.isEmpty()
        }
        id
    }

    /** Each book of the library: its name and what its first page holds, or what went wrong reading it. */
    private fun books(id: KomgaLibraryId): Map<String, String> = runBlocking {
        val api = env.offline.komgaApi.bookApi
        api.getBookList(KomgaBookSearch(null, null), KomgaPageRequest(unpaged = true)).content
            .filter { it.libraryId == id }
            .associate { book ->
                val page = runCatching { String(api.getPage(book.id, 1)) }
                book.name to page.getOrElse { "failed: ${it::class.simpleName}: ${it.message}" }
            }
    }

    private fun series(id: KomgaLibraryId): Set<String> = runBlocking {
        env.repositories.seriesRepository.findAllByLibraryId(id).map { it.name }.toSet()
    }

    @Test
    fun namesWrittenTheMacWayAndTheWindowsWayAreBothRead() {
        // "é" as one letter (NFC, Windows and Linux) and as "e" with its accent after it (NFD, from a Mac)
        val composed = "Caf\u00e9"
        val decomposed = "Cafe\u0301"
        cbz(library.resolve("$composed/$composed 01.cbz"), "composed")
        cbz(library.resolve("$decomposed/$decomposed 01.cbz"), "decomposed")
        cbz(library.resolve("Plain/Plain 01.cbz"), "plain")

        val id = addAndScan()

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals(3, series(id).size, "each folder is a series")
        val read = books(id).values
        assertEquals(setOf("composed", "decomposed", "plain"), read.toSet(), "each book opens: $read")
    }

    @Test
    fun pathsLongerThanWindowsOldLimitAreRead() {
        // past 260 characters in all, the limit of Windows' old ways of opening a file
        val longSeries = "A series with a very long name, " + "and more of it ".repeat(8)
        // each name under 255 characters, which no file system goes past; the whole path well past 260
        val longBook = "Volume 01, " + "with a long subtitle ".repeat(8) + "and the end.cbz"
        val book = library.resolve(longSeries.trim()).resolve(longBook)
        cbz(book, "long")
        cbz(library.resolve("Short/Short 01.cbz"), "short")
        assert(book.absolutePath.length > 300) { "the path is ${book.absolutePath.length} long" }

        val id = addAndScan()

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals(setOf("long", "short"), books(id).values.toSet())
    }

    @Test
    fun symbolicLinksNeitherLoopNorStopTheScan() {
        cbz(library.resolve("Real/Real 01.cbz"), "real")
        val elsewhere = temp.resolve("Elsewhere").apply { cbz(resolve("Linked 01.cbz"), "linked") }
        try {
            // one to a folder outside the library, one back to the library itself (a loop)
            Files.createSymbolicLink(library.resolve("Linked").toPath(), elsewhere.toPath())
            Files.createSymbolicLink(library.resolve("Real/Loop").toPath(), library.toPath())
        } catch (e: Exception) {
            println("symbolic links can't be made here, left out: ${e::class.simpleName}: ${e.message}")
            return
        }

        val id = addAndScan()

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals("real", books(id)["Real 01"])
        assertEquals(LocalLibraryStatus.READY, runBlocking { env.repositories.localLibraryRepository.find(id) }?.status)
        assert(elsewhere.resolve("Linked 01.cbz").exists()) { "the linked folder's book is still there" }
    }

    @Test
    fun namesThatDifferOnlyInCaseAreTwoBooks() {
        val upper = library.resolve("Saga/Saga 01.cbz")
        cbz(upper, "upper")
        val lower = library.resolve("Saga/saga 01.cbz")
        if (lower.exists()) {
            println("this disk doesn't tell names apart by case, left out")
            return
        }
        cbz(lower, "lower")

        val id = addAndScan()

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals(setOf("upper", "lower"), books(id).values.toSet())
    }

    @Test
    fun aFileOrFolderThatCanNotBeReadIsLeftOutAndTheRestRead() {
        cbz(library.resolve("Open/Open 01.cbz"), "open")
        val shut = library.resolve("Open/Shut 01.cbz").apply { cbz(this, "shut") }
        val shutFolder = library.resolve("Shut series").apply { cbz(resolve("Inside 01.cbz"), "inside") }
        val couldShut = shut.setReadable(false, false) && !shut.canRead() &&
            shutFolder.setReadable(false, false) && shutFolder.setExecutable(false, false)
        if (!couldShut || shutFolder.listFiles() != null) {
            println("files can't be made unreadable here (Windows, or the tests run as root), left out")
            return
        }

        val id = addAndScan()

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals("open", books(id)["Open 01"])
        assertEquals(LocalLibraryStatus.READY, runBlocking { env.repositories.localLibraryRepository.find(id) }?.status)
        // said as a file it may not read, not as a damaged one
        assertEquals(LocalBookTrouble.NO_LEAVE, troubleOf(id, "Shut 01"))

        // its leave given back, without its date changing: the next look opens it
        shut.setReadable(true, false)
        runBlocking { local.rescan(id).join() }
        assertEquals("shut", books(id)["Shut 01"])
        assert(shut.exists() && shutFolder.exists()) { "nothing was removed" }
    }

    private fun troubleOf(id: KomgaLibraryId, name: String): String? = runBlocking {
        val ids = env.repositories.bookRepository.findAllIdsByLibraryId(id)
        val book = env.repositories.bookRepository.findIn(ids).first { it.name == name }
        env.repositories.mediaRepository.find(book.id)?.comment
    }

    /** A series folder that could be read, then can't: the series stays, with its books, until it can be read again. */
    @Test
    fun aSeriesFolderShutAfterItWasReadIsKept() {
        cbz(library.resolve("Kept/Kept 01.cbz"), "kept")
        cbz(library.resolve("Other/Other 01.cbz"), "other")
        val id = addAndScan()
        assertEquals(setOf("Kept", "Other"), series(id))
        val kept = library.resolve("Kept")
        if (!(kept.setReadable(false, false) && kept.setExecutable(false, false)) || kept.listFiles() != null) {
            println("folders can't be shut here (Windows, or the tests run as root), left out")
            return
        }

        runBlocking { local.rescan(id).join() }

        println("series: ${series(id)}; books: ${books(id)}")
        assertEquals(setOf("Kept", "Other"), series(id), "a folder it may not read is no folder that is gone")
        assert(runBlocking { env.repositories.seriesRepository.findAllByLibraryId(id) }.none { it.deleted }) {
            "no series is marked gone"
        }
        kept.setReadable(true, false); kept.setExecutable(true, false)
        runBlocking { local.rescan(id).join() }
        assertEquals("kept", books(id)["Kept 01"])
    }
}
