// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.offline.local.LocalFolderAccess
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.OfflineLogEntry
import snd.komga.client.book.KomgaBookId
import java.io.File
import java.io.IOException
import java.sql.DriverManager
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * fork (19 Dec, integration-test review): the disk fills up. What must hold: the app says so in plain words, leaves
 * no half-written file behind, keeps its database whole, and works again once there is room.
 *
 * It needs a small filesystem of its own, named by SMALL_DISK (a few MB; `packaging/test-small-disk.sh` runs it in
 * Docker on a RAM disk of 16 MB). Without one nothing is done: it fills the disk it is on.
 */
class DiskFullTest {
    private val small: File? = System.getenv("SMALL_DISK")?.let(::File)?.takeIf { it.isDirectory }
        .also { if (it == null) println("DiskFullTest: no small disk given (SMALL_DISK), nothing done") }
    private val envs = mutableListOf<OfflineTestEnvironment>()

    @AfterTest
    fun cleanup() {
        envs.forEach { runCatching { it.close() } }
        small?.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun env(): OfflineTestEnvironment =
        OfflineTestEnvironment(folder = File(small, "app").apply { mkdirs() }).also { envs += it }

    /** Fills the disk with a file of its own until fewer than [leave] bytes are free. */
    private fun fill(leave: Long = 0): File {
        val filler = File(small, "filler")
        val chunk = ByteArray(64 * 1024)
        try {
            filler.outputStream().use { out ->
                while (small!!.usableSpace > leave) {
                    out.write(chunk, 0, minOf(chunk.size.toLong(), small.usableSpace).toInt())
                }
            }
        } catch (_: IOException) {
            // full: that's what was wanted
        }
        return filler
    }

    @Test
    fun aDownloadThatFillsTheDiskSaysSoAndLeavesNothing() = runBlocking {
        if (small == null) return@runBlocking
        val env = env()
        val komga = env.komga
        val series = komga.series("s1", komga.library("l1", "Comics"), "Saga")
        val big = komga.book("b1", series, 1).apply { file = Random(1).nextBytes(DISK_BYTES * 2) }
        val little = komga.book("b2", series, 2)

        val event = env.offline.downloadService.downloadBook(KomgaBookId(big.id)).toList().last()

        val error = assertIs<DownloadEvent.BookDownloadError>(event).error
        assertEquals(ErrorKind.DEVICE_FULL, errorKind(error), "said as a full device, not in the system's words")
        assertEquals(emptyList(), env.downloadedFiles(), "no half-written file is left")
        assertTrue(env.repositories.bookRepository.find(KomgaBookId(big.id))?.fileDownloaded != true)

        val next = env.offline.downloadService.downloadBook(KomgaBookId(little.id)).toList().last()
        assertIs<DownloadEvent.BookDownloadCompleted>(next, "with room again, the next download works")
    }

    @Test
    fun theDatabaseOnAFullDiskRefusesTheWriteAndStaysWhole() = runBlocking {
        if (small == null) return@runBlocking
        val env = env()
        val journal = env.repositories.logJournalRepository
        val first = OfflineLogEntry(message = "before the disk filled", type = OfflineLogEntry.Type.INFO)
        journal.save(first)

        val filler = fill()
        val refused = assertFailsWith<Exception> {
            // the app's log of what it did: written to all the time, and one of them has to grow the database file
            repeat(FULL_TRIES) { n -> journal.save(info("entry $n ".repeat(50))) }
        }
        assertEquals(ErrorKind.DEVICE_FULL, errorKind(refused), "said as a full device: ${refused.message}")

        // with room again, the next writes go in, each once (they went in outside a transaction, and the retry
        // broke the unique key, until SturdyDataSource)
        filler.delete()
        repeat(3) { n -> journal.save(info("after there was room again $n")) }
        assertEquals(first.message, journal.get(first.id).message, "what was there is still there")
        assertEquals(
            (listOf(first.message) + (0..2).map { "after there was room again $it" }).sorted(),
            journal.findAll(limit = 100, offset = 0).content.map { it.message }.sorted(),
            "the refused writes left nothing behind",
        )
        val database = File(env.folder, "db/offline.sqlite")
        DriverManager.getConnection("jdbc:sqlite:${database.path}").use { connection ->
            connection.createStatement().executeQuery("PRAGMA integrity_check").use {
                assertTrue(it.next())
                assertEquals("ok", it.getString(1), "the database is whole")
            }
        }
    }

    @Test
    fun aFileReplacedOnAFullDiskKeepsTheOldOneWhole() {
        if (small == null) return
        val folder = File(small, "Comics/Saga").apply { mkdirs() }
        val details = File(folder, "series.json").apply { writeText("""{"title":"Saga"}""") }
        val access = LocalFolderAccess()

        val filler = fill(leave = 4 * 1024)
        val refused = assertFailsWith<Exception> { access.writeFile(folder.path, "series.json", ByteArray(64 * 1024)) }

        assertEquals(ErrorKind.DEVICE_FULL, errorKind(refused), "said as a full device: ${refused.message}")
        assertEquals("""{"title":"Saga"}""", details.readText(), "the old file is untouched")
        assertEquals(listOf("series.json"), folder.list()!!.sorted(), "no half-written copy is left beside it")
        filler.delete()
    }

    private fun info(message: String) = OfflineLogEntry(message = message, type = OfflineLogEntry.Type.INFO)

    private companion object {
        /** The size of the RAM disk the script makes. */
        const val DISK_BYTES = 16 * 1024 * 1024

        /** Enough rows that one of them has to grow the database file. */
        const val FULL_TRIES = 2_000
    }
}
