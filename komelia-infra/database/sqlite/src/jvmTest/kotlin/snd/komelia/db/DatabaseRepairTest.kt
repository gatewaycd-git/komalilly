// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.runBlocking
import snd.komelia.ErrorKind
import snd.komelia.db.offline.ExposedLogJournalRepository
import snd.komelia.db.settings.ExposedSettingsRepository
import snd.komelia.errorKind
import snd.komelia.offline.sync.model.OfflineLogEntry
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * fork (19 Dec, integration-test review, the user: "your way is fine"): a damaged database at an ordinary start. The
 * app is told which one ([DamagedDatabaseException]); a repair sets the damaged file aside whole, makes a new one and
 * copies in every row that can still be read; the app then starts with it.
 */
class DatabaseRepairTest {
    private val temp: File = createTempDirectory("komalilly-repair-test").toFile()
    private val opened = mutableListOf<KomeliaDatabase>()

    @AfterTest
    fun cleanup() {
        opened.forEach { it.close() }
        temp.deleteRecursively()
    }

    private fun open(folder: File, onRepaired: (RepairReport) -> Unit = {}) =
        KomeliaDatabase(folder.path, onRepaired).also { opened += it }

    /** A folder with both databases as the app leaves them: settings, and [entries] rows in the app's log. */
    private fun folderWithData(entries: Int = ENTRIES): File {
        val folder = File(temp, "data-${opened.size}").apply { mkdirs() }
        val database = KomeliaDatabase(folder.path)
        runBlocking {
            val settings = ExposedSettingsRepository(database.app)
            settings.save((settings.get() ?: AppSettings()).copy(cardWidth = 321))
            val journal = ExposedLogJournalRepository(database.offline)
            repeat(entries) { journal.save(info("entry $it ".repeat(20))) }
        }
        database.close()
        // everything into the files themselves, so that damage written into them isn't hidden by the write-ahead log
        for (name in listOf("komelia.sqlite", "offline.sqlite")) {
            sql(File(folder, name)) { c -> c.createStatement().use { it.execute("PRAGMA wal_checkpoint(TRUNCATE)") } }
        }
        return folder
    }

    /** The pages LOG_JOURNAL's rows are on, in order (SQLite's dbstat; pages count from 1). */
    private fun logRowPages(file: File): List<Int> = sql(file) { c ->
        c.createStatement().use { s ->
            s.executeQuery("SELECT pageno FROM dbstat WHERE name = 'LOG_JOURNAL' AND pagetype = 'leaf' ORDER BY pageno")
                .use { r -> buildList { while (r.next()) add(r.getInt(1)) } }
        }
    }

    private fun scribble(file: File, at: Long, bytes: Int) =
        RandomAccessFile(file, "rw").use { it.seek(at); it.write(ByteArray(bytes) { 0x5A }) }

    private fun <T> sql(file: File, query: (Connection) -> T): T =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use(query)

    private fun rows(file: File, table: String): Int = sql(file) { c ->
        c.createStatement().use { s ->
            s.executeQuery("SELECT count(*) FROM \"$table\"").use { it.next(); it.getInt(1) }
        }
    }

    private fun integrity(file: File): String = sql(file) { c ->
        c.createStatement().use { s -> s.executeQuery("PRAGMA integrity_check").use { it.next(); it.getString(1) } }
    }

    @Test
    fun aFileThatIsNoDatabaseStopsTheStartAndSaysWhichOne() {
        val folder = folderWithData()
        scribble(File(folder, "offline.sqlite"), 0, 100)

        val damaged = assertFailsWith<DamagedDatabaseException> { open(folder) }

        assertEquals(StoredData.OFFLINE, damaged.data)
        assertFalse(damaged.noticedWhileRunning)
        assertEquals(ErrorKind.DAMAGED_DATA, errorKind(damaged.cause!!))
        // the app's database, opened before it, is closed again: it can be moved (Windows refuses an open file)
        val app = File(folder, "komelia.sqlite")
        assertTrue(app.renameTo(File(folder, "moved.sqlite")) && File(folder, "moved.sqlite").renameTo(app))
    }

    @Test
    fun aRepairKeepsTheDamagedFileAsItWasAndTheAppStartsAgain() {
        val folder = folderWithData()
        val offline = File(folder, "offline.sqlite")
        scribble(offline, 0, 100)
        val damagedBytes = offline.readBytes()

        val report = DatabaseRepair(folder).repair(StoredData.OFFLINE)

        assertEquals(File(folder, "damaged"), report.keptAt.parentFile, "kept in the folder 'damaged'")
        assertTrue(damagedBytes.contentEquals(report.keptAt.readBytes()), "kept byte for byte")
        assertEquals(Saved.NONE, report.groups[DataGroup.LOG], "nothing could be read of a file that is no database")
        val database = open(folder)
        runBlocking {
            assertEquals(321, ExposedSettingsRepository(database.app).get()!!.cardWidth, "the other database untouched")
            ExposedLogJournalRepository(database.offline).save(info("new"))
        }
    }

    @Test
    fun damageInTheMiddleIsNotedWhileInUseAndTheRepairSavesTheRest() {
        val folder = folderWithData()
        val offline = File(folder, "offline.sqlite")
        // two whole pages of the log's own rows, halfway (by the file's middle it was at times an index's page: no
        // row was lost then, and the repair rightly said all were saved)
        logRowPages(offline).let { it.subList(it.size / 2, it.size / 2 + 2) }
            .forEach { page -> scribble(offline, (page - 1L) * PAGE, PAGE) }

        // it opens; reading the damaged part fails, as a damaged database, and is noted for the next start
        val running = open(folder)
        val failed = assertFailsWith<Exception> {
            runBlocking { ExposedLogJournalRepository(running.offline).findAll(limit = ENTRIES, offset = 0) }
        }
        assertEquals(ErrorKind.DAMAGED_DATA, errorKind(failed))
        running.close()
        val next = assertFailsWith<DamagedDatabaseException> { open(folder) }
        assertTrue(next.noticedWhileRunning)
        assertEquals(StoredData.OFFLINE, next.data)

        val report = DatabaseRepair(folder).repair(StoredData.OFFLINE)

        val log = report.tables.single { it.table == "LOG_JOURNAL" }
        assertEquals(Saved.PART, log.saved)
        // the damage is halfway: only the rows on its two pages are lost, those after it are read too
        assertTrue(log.rows in ENTRIES * 9 / 10 until ENTRIES, "rows saved: ${log.rows} of $ENTRIES")
        assertEquals(log.rows, rows(offline, "LOG_JOURNAL"))
        assertEquals("ok", integrity(offline))
        val others = report.tables.filter { it.table != "LOG_JOURNAL" }
        assertTrue(others.all { it.saved == Saved.WHOLE }, "$others")
        runBlocking { ExposedLogJournalRepository(open(folder).offline).findAll(limit = ENTRIES, offset = 0) }
    }

    @Test
    fun theFirstPagesDamagedTheTableListIsLostAndSaidSo() {
        val folder = folderWithData()
        scribble(File(folder, "komelia.sqlite"), 0, 4096 * 2)

        val damaged = assertFailsWith<DamagedDatabaseException> { open(folder) }
        assertEquals(StoredData.APP, damaged.data)
        val report = DatabaseRepair(folder).repair(StoredData.APP)

        assertEquals(Saved.NONE, report.groups[DataGroup.SETTINGS])
        // none saved: the app starts from its defaults
        runBlocking { assertEquals(null, ExposedSettingsRepository(open(folder).app).get()) }
    }

    @Test
    fun rowsWhoseParentWasLostAreLeftOut() {
        val folder = folderWithData(entries = 1)
        val offline = File(folder, "offline.sqlite")
        // a book of a series that isn't there, as a lost page of series would leave it
        sql(offline) { c ->
            c.createStatement().use { it.execute("PRAGMA foreign_keys = OFF") }
            insertFilled(c, "BOOK", mapOf("id" to "b1", "series_id" to "missing", "library_id" to "missing"))
        }

        val report = DatabaseRepair(folder).repair(StoredData.OFFLINE)

        assertEquals(Saved.PART, report.tables.single { it.table == "BOOK" }.saved)
        assertEquals(0, rows(offline, "BOOK"))
        val orphansLeft = sql(offline) { c ->
            c.createStatement().use { s -> s.executeQuery("PRAGMA foreign_key_check").use { it.next() } }
        }
        assertFalse(orphansLeft)
    }

    @Test
    fun aRepairOfAWholeRealDatabaseKeepsEveryRow() {
        val fixtures = File("src/jvmTest/resources/db-fixtures").listFiles().orEmpty().filter { it.isDirectory }
        assertTrue(fixtures.isNotEmpty(), "run from the module directory")
        for (fixture in fixtures) {
            val folder = File(temp, fixture.name).also { fixture.copyRecursively(it) }
            open(folder).close()    // brought up to this version first, as the app does on start
            for (data in listOf(StoredData.APP, StoredData.OFFLINE)) {
                val file = File(folder, data.fileName)
                val before = tableRows(file)
                val report = DatabaseRepair(folder).repair(data)
                assertEquals(before, tableRows(file), "${fixture.name}/${data.fileName}")
                assertTrue(report.tables.all { it.saved == Saved.WHOLE }, "${fixture.name}: ${report.tables}")
            }
            open(folder)
        }
    }

    @Test
    fun booksOpenedFromOtherAppsAreRepairedWithoutAsking() {
        val folder = folderWithData(entries = 1)
        open(folder).apply { openedFiles }.close()
        scribble(File(folder, "opened-files.sqlite"), 0, 100)

        var report: RepairReport? = null
        val database = open(folder) { report = it }
        runBlocking { ExposedLogJournalRepository(database.openedFiles).findAll(limit = 1, offset = 0) }

        assertEquals(StoredData.OPENED_FILES, report?.data)
        assertTrue(report!!.keptAt.exists())
    }

    private fun tableRows(file: File): Map<String, Int> = sql(file) { c ->
        val tables = c.createStatement().use { s ->
            s.executeQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                    "AND name <> 'flyway_schema_history'"
            )
                .use { r -> buildList { while (r.next()) add(r.getString(1)) } }
        }
        tables.associateWith { rows(file, it) }
    }

    /** A row with [values], and something in every other column that must have one. */
    private fun insertFilled(c: Connection, table: String, values: Map<String, Any>) {
        val columns = c.createStatement().use { s ->
            s.executeQuery("PRAGMA table_info(\"$table\")").use { r ->
                buildList {
                    while (r.next()) {
                        val name = r.getString("name")
                        if (r.getInt("notnull") == 1 || name in values) add(name to r.getString("type"))
                    }
                }
            }
        }
        val names = columns.joinToString { "\"${it.first}\"" }
        val sql = "INSERT INTO \"$table\" ($names) VALUES (${columns.joinToString { "?" }})"
        c.prepareStatement(sql).use { insert ->
            columns.forEachIndexed { i, (name, type) ->
                insert.setObject(i + 1, values[name] ?: if (type.contains("INT", ignoreCase = true)) 0 else "x")
            }
            insert.executeUpdate()
        }
    }

    private fun info(message: String) = OfflineLogEntry(message = message, type = OfflineLogEntry.Type.INFO)

    private companion object {
        const val ENTRIES = 3000
        const val PAGE = 4096
    }

    private fun cardWidth(folder: File): Int? {
        val database = KomeliaDatabase(folder.path)
        return try {
            runBlocking { ExposedSettingsRepository(database.app).get()?.cardWidth }
        } finally {
            database.close()
        }
    }

    /**
     * A repair stopped at each move of a file, one after the other (the damaged file, its log and the log's index, and
     * the new one): the next start opened an empty app, and so did "Try again" (23 Dec).
     */
    @Test
    fun aRepairThatStopsPartWayLosesNothing() {
        for (tryAgain in listOf(false, true)) for (stopAt in 1..4) {
            val folder = folderWithData(entries = 1)
            val file = File(folder, "komelia.sqlite")
            File(file.path + "-wal").writeBytes(ByteArray(0))
            File(file.path + "-shm").writeBytes(ByteArray(0))
            var moves = 0
            val stopping = DatabaseRepair(folder) { from, to ->
                if (++moves == stopAt) throw IOException("the disk went away")
                Files.move(from.toPath(), to.toPath())
            }
            val what = "stopped at move $stopAt, ${if (tryAgain) "tried again" else "started again"}"

            assertFailsWith<IOException>(what) { stopping.repair(StoredData.APP) }
            if (tryAgain) {
                val report = DatabaseRepair(folder).repair(StoredData.APP)
                assertTrue(report.keptAt.exists(), what)
                assertEquals(Saved.WHOLE, report.groups[DataGroup.SETTINGS], what)
            }

            assertEquals(321, cardWidth(folder), what)
            assertEquals(321, cardWidth(folder), "$what, and at the start after that")
            val left = File(folder, "damaged").list().orEmpty().filter { it.endsWith(".ready") || ".making" in it }
            assertEquals(emptyList(), left, what)
        }
    }

    @Test
    fun aRepairThatCantMakeTheNewDatabaseLeavesTheOldOneInItsPlace() {
        val folder = folderWithData(entries = 1)
        val inTheWay = File(folder, "damaged").apply { writeText("a file, where the folder should be") }

        assertFailsWith<IOException> { DatabaseRepair(folder).repair(StoredData.APP) }

        assertEquals(321, cardWidth(folder))
        inTheWay.delete()
        DatabaseRepair(folder).repair(StoredData.APP)
        assertEquals(321, cardWidth(folder))
    }

    /** "Not now" after a repair that stopped: the app goes on with the old file, and the new one must not come back. */
    @Test
    fun aNewDatabaseFromAnEarlierTryNeverReplacesOneThatWasUsedSince() {
        val folder = folderWithData(entries = 1)
        val stopping = DatabaseRepair(folder) { _, _ -> throw IOException("the file is in use") }
        assertFailsWith<IOException> { stopping.repair(StoredData.APP) }
        val database = KomeliaDatabase(folder.path)
        runBlocking {
            val settings = ExposedSettingsRepository(database.app)
            settings.save(settings.get()!!.copy(cardWidth = 400))
        }
        database.close()

        assertEquals(400, cardWidth(folder))
        // the app's data reset by hand: that is an empty app, not one from the earlier try
        listOf("", "-wal", "-shm").forEach { File(folder, "komelia.sqlite$it").delete() }
        assertEquals(null, cardWidth(folder))
    }

    /** The new one can't be put in its place at the start either: that is said, and no empty one is made. */
    @Test
    fun aRepairThatCantBeFinishedAtTheStartIsOfferedAgain() {
        val folder = folderWithData(entries = 1)
        var moves = 0
        val stopping = DatabaseRepair(folder) { from, to ->
            if (++moves == 2) throw IOException("the disk went away")
            Files.move(from.toPath(), to.toPath())
        }
        assertFailsWith<IOException> { stopping.repair(StoredData.APP) }
        // something of the damaged one came back, and its place in the folder of damaged files is taken
        val kept = File(folder, "damaged").listFiles()!!.single { it.name.endsWith(".sqlite") }
        File(folder, "komelia.sqlite-wal").writeBytes(ByteArray(0))
        val taken = File(kept.path + "-wal").apply { mkdirs() }
        File(taken, "x").writeText("x")

        assertEquals(StoredData.APP, assertFailsWith<DamagedDatabaseException> { open(folder) }.data)

        assertFalse(File(folder, "komelia.sqlite").exists())
        taken.deleteRecursively()
        assertEquals(321, cardWidth(folder))
    }

    /** Finished at the start, it is repaired: the note that it was damaged must not offer the repair once more. */
    @Test
    fun aRepairFinishedAtTheStartIsNotOfferedAgain() {
        val folder = folderWithData()
        val offline = File(folder, "offline.sqlite")
        logRowPages(offline).let { scribble(offline, (it[it.size / 2] - 1L) * PAGE, PAGE) }
        val running = open(folder)
        assertFailsWith<Exception> {
            runBlocking { ExposedLogJournalRepository(running.offline).findAll(limit = ENTRIES, offset = 0) }
        }
        running.close()
        assertTrue(assertFailsWith<DamagedDatabaseException> { open(folder) }.noticedWhileRunning)
        val stopping = DatabaseRepair(folder) { from, to ->
            if (from.name.endsWith(".ready")) throw IOException("the disk went away")
            Files.move(from.toPath(), to.toPath())
        }
        assertFailsWith<IOException> { stopping.repair(StoredData.OFFLINE) }

        runBlocking { ExposedLogJournalRepository(open(folder).offline).findAll(limit = ENTRIES, offset = 0) }
    }
}
