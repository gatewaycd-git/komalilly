// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import io.github.oshai.kotlinlogging.KotlinLogging
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import snd.komelia.db.migrations.AppMigrations
import snd.komelia.db.migrations.OfflineMigrations
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.sql.Connection
import java.sql.SQLException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val logger = KotlinLogging.logger {}

/** What a repair saved of one kind of the app's data. */
enum class DataGroup {
    SETTINGS, READER_SETTINGS, FONTS, FIND_DETAILS, SERVERS, BOOKS, LOCAL_LIBRARIES, PROGRESS, WAITING, LOG, OTHER;

    companion object {
        fun of(table: String): DataGroup = when {
            table in SETTINGS_TABLES -> SETTINGS
            table in READER_TABLES || table.startsWith("BookColor") -> READER_SETTINGS
            table == "UserFonts" -> FONTS
            table == "FindDetailsCopies" -> FIND_DETAILS
            table == "OFFLINE_MEDIA_SERVER" || table == "KOMGA_COPY" || table.startsWith("USER") -> SERVERS
            table.startsWith("LOCAL_LIBRARY") -> LOCAL_LIBRARIES
            table.startsWith("READ_PROGRESS") -> PROGRESS
            table == "TASK" -> WAITING
            table == "LOG_JOURNAL" -> LOG
            BOOK_TABLES.any { table.startsWith(it) } -> BOOKS
            else -> OTHER
        }

        private val SETTINGS_TABLES = setOf("AppSettings", "HomeScreenFilters", "KomfSettings", "SETTINGS")
        private val READER_TABLES =
            setOf("ImageReaderSettings", "EpubReaderSettings", "ColorCurvePresets", "ColorLevelsPresets")
        private val BOOK_TABLES = listOf("BOOK", "MEDIA", "SERIES", "LIBRARY", "COLLECTION", "THUMBNAIL_")
    }
}

/** [WHOLE]: every row came through; [PART]: some couldn't be read; [NONE]: nothing could be read. */
enum class Saved { WHOLE, PART, NONE }

data class TableRepair(val table: String, val rows: Int, val saved: Saved) {
    val group: DataGroup get() = DataGroup.of(table)
}

/** What a repair did: where the damaged file is kept, and what came through of each table. */
data class RepairReport(val data: StoredData, val keptAt: File, val tables: List<TableRepair>) {
    /** Each kind of data, with the worst of its tables; tables that were empty anyway don't count. */
    val groups: Map<DataGroup, Saved>
        get() = tables.filter { it.rows > 0 || it.saved != Saved.WHOLE }
            .groupBy { it.group }
            .mapValues { (_, tables) -> tables.maxOf { it.saved } }
            .toSortedMap()

    /** The kinds of data that came through so: whole, in part, or not at all. */
    fun groupsSaved(saved: Saved): List<DataGroup> = groups.filterValues { it == saved }.keys.toList()
}

/**
 * fork (19 Dec, integration-test review): repairs one of the app's databases. A new one is made, and every row that can
 * still be read is copied into it; the damaged file is set aside (never deleted) in the folder `damaged` beside it,
 * with its write-ahead log. Its database must not be open.
 *
 * fork (23 Dec): the new one is made in that folder too, and changes places with the damaged one only when it is
 * whole. A repair that stopped (a full disk, say) had set the damaged file aside already: the next start, or the next
 * try, then found nothing in its place and made an empty one. Stopped while they change places, it is gone on with
 * ([finishRepair]).
 *
 * Rows are read in the order SQLite keeps them; where that order meets a damaged part, reading starts again further on,
 * so that what lies after the damage is saved too. Rows whose parent was lost (a book whose series couldn't be read)
 * are left out, as the app expects every one to have it.
 */
class DatabaseRepair internal constructor(
    private val folder: File,
    /** Moves a file; a test can make it fail here. */
    private val moveFile: (File, File) -> Unit,
) {
    constructor(folder: File) : this(folder, ::move)

    private val aside = File(folder, "damaged")

    fun repair(data: StoredData): RepairReport {
        val file = File(folder, data.fileName)
        val earlier = readyFor(file)
        // an earlier try stopped after the damaged file was set aside: it is read from there
        val stopped = if (file.exists()) null else earlier.firstOrNull()
        if (stopped != null) setAside(file, keptFor(stopped))
        val kept = stopped?.let { keptFor(it) } ?: newKeptFile(file)
        val making = File(kept.path + MAKING)
        val ready = File(kept.path + READY)
        val tables = try {
            Files.createDirectories(aside.toPath())
            removeWithLog(making)
            makeNew(making, data)
            copyRows(from = if (stopped != null) kept else file, to = making)
        } catch (e: Throwable) {
            removeWithLog(making)
            throw e
        }
        // whole from here on: until it is in its place, the next start puts it there
        Files.move(making.toPath(), ready.toPath(), StandardCopyOption.REPLACE_EXISTING)
        earlier.filter { it != ready }.forEach { it.delete() }
        changePlaces(file, ready)
        logger.warn {
            "${data.fileName} repaired; the damaged file is kept as $kept; ${tables.filter { it.saved != Saved.WHOLE }}"
        }
        return RepairReport(data, kept, tables)
    }

    /**
     * The app starts without repairing a database found damaged while in use (it opens): the note of it is dropped.
     * It is noted again when the damage is next met.
     */
    fun notNow(data: StoredData) = DamageNotes.clear(File(folder, data.fileName))

    /**
     * A repair that stopped between setting the damaged file aside and putting the new one in its place is finished.
     * With the damaged file still there, it was used as it is since: a new one from before is out of date, and goes.
     */
    fun finishRepair(data: StoredData) {
        val file = File(folder, data.fileName)
        val ready = readyFor(file)
        if (file.exists()) ready.forEach { it.delete() }
        else ready.firstOrNull()?.let {
            changePlaces(file, it)
            logger.warn { "the repair of ${data.fileName} is finished; the damaged file is kept as ${keptFor(it)}" }
        }
    }

    /** New databases that didn't get to their place, the latest first. */
    private fun readyFor(file: File): List<File> = aside.listFiles().orEmpty()
        .filter { it.name.startsWith(file.nameWithoutExtension + "-") && it.name.endsWith(READY) }
        .sortedByDescending { it.name }

    /** Where the damaged file that [ready] was made from is kept, or goes. */
    private fun keptFor(ready: File) = File(ready.path.removeSuffix(READY))

    private fun changePlaces(file: File, ready: File) {
        setAside(file, keptFor(ready))
        moveFile(ready, file)
        DamageNotes.clear(file)
    }

    /** A new database that wasn't finished, with whatever SQLite had beside it. */
    private fun removeWithLog(making: File) =
        listOf("", "-journal", "-wal", "-shm").forEach { File(making.path + it).delete() }

    private fun newKeptFile(file: File): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        var kept = File(aside, "${file.nameWithoutExtension}-$stamp.sqlite")
        var n = 1
        while (kept.exists()) kept = File(aside, "${file.nameWithoutExtension}-$stamp-${n++}.sqlite")
        return kept
    }

    /** All of [file] goes to [kept]: its log and the log's index too, named so that SQLite pairs them again. */
    private fun setAside(file: File, kept: File) {
        for (suffix in listOf("", "-wal", "-shm")) {
            val part = File(file.path + suffix)
            if (part.exists()) moveFile(part, File(kept.path + suffix))
        }
    }

    private fun makeNew(file: File, data: StoredData) {
        val config = SQLiteConfig().apply {
            // all of it in the one file, which is moved when it's whole
            setJournalMode(SQLiteConfig.JournalMode.DELETE)
            enforceForeignKeys(true)
        }
        val source = SQLiteDataSource(config).apply { url = "jdbc:sqlite:${file.path}" }
        migrate(source, if (data == StoredData.APP) AppMigrations() else OfflineMigrations())
    }

    private fun copyRows(from: File, to: File): List<TableRepair> {
        val old = openOld(from)
        try {
            connect(to, readOnly = false).use { new ->
                new.createStatement().use { it.execute("PRAGMA foreign_keys = OFF") }
                new.autoCommit = false
                val tables = tablesOf(new).map { table ->
                    if (old == null) TableRepair(table, 0, Saved.NONE) else copyTable(old, new, table)
                }
                val cut = leaveOutOrphans(new)
                new.commit()
                return tables.map { table ->
                    if (table.table in cut && table.saved == Saved.WHOLE) table.copy(saved = Saved.PART) else table
                }
            }
        } finally {
            old?.close()
        }
    }

    /** The damaged file, read only; a file SQLite can't open at all gives nothing. */
    private fun openOld(file: File): Connection? =
        runCatching { connect(file, readOnly = true) }
            // read only needs the log's index beside it: without it, opened as it is (it's the kept copy)
            .recoverCatching { connect(file, readOnly = false) }
            .onFailure { logger.warn(it) { "the damaged ${file.name} can't be opened: nothing can be copied" } }
            .getOrNull()

    private fun connect(file: File, readOnly: Boolean): Connection =
        SQLiteDataSource(SQLiteConfig().apply { setReadOnly(readOnly) })
            .apply { url = "jdbc:sqlite:${file.path}" }
            .connection

    private fun tablesOf(connection: Connection): List<String> = connection.createStatement().use { statement ->
        statement.executeQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name <> 'flyway_schema_history' ORDER BY name"
        ).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
    }

    private fun columnsOf(connection: Connection, table: String): List<String> =
        connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA table_info(${quoted(table)})")
                .use { rows -> buildList { while (rows.next()) add(rows.getString("name")) } }
        }

    private fun copyTable(old: Connection, new: Connection, table: String): TableRepair {
        val columns = try {
            val there = columnsOf(old, table).toSet()
            columnsOf(new, table).filter { it in there }
        } catch (e: SQLException) {
            logger.warn(e) { "$table: its columns can't be read" }
            emptyList()
        }
        if (columns.isEmpty()) return TableRepair(table, 0, Saved.NONE)

        val names = columns.joinToString { quoted(it) }
        val insert = new.prepareStatement(
            "INSERT OR REPLACE INTO ${quoted(table)} ($names) VALUES (${columns.joinToString { "?" }})"
        )
        var copied = 0
        var missed = false
        var after = Long.MIN_VALUE
        insert.use {
            while (true) {
                val reached = try {
                    readFrom(old, table, names, after) { rowId, values ->
                        try {
                            values.forEachIndexed { i, value -> insert.setObject(i + 1, value) }
                            insert.executeUpdate()
                            copied++
                        } catch (e: SQLException) {
                            logger.warn(e) { "$table: a row couldn't be written" }
                            missed = true
                        }
                        after = rowId
                    }
                    null
                } catch (e: SQLException) {
                    logger.warn(e) { "$table: damaged after row $after" }
                    missed = true
                    nextReadable(old, table, after)
                }
                if (reached == null) break
                after = reached - 1
            }
        }
        val saved = when {
            !missed -> Saved.WHOLE
            copied > 0 -> Saved.PART
            else -> Saved.NONE
        }
        return TableRepair(table, copied, saved)
    }

    private fun readFrom(
        old: Connection,
        table: String,
        names: String,
        after: Long,
        row: (Long, List<Any?>) -> Unit,
    ) {
        val sql = "SELECT rowid, $names FROM ${quoted(table)} WHERE rowid > ? ORDER BY rowid"
        old.prepareStatement(sql).use { select ->
            select.setLong(1, after)
            select.executeQuery().use { rows ->
                val count = rows.metaData.columnCount
                while (rows.next()) row(rows.getLong(1), (2..count).map { rows.getObject(it) })
            }
        }
    }

    /**
     * The first row past a damaged part that can be read: looked for ever further on. Null: none. It is always past
     * the row after [after] (the one that couldn't be read), so that the reading goes on further every time.
     */
    private fun nextReadable(old: Connection, table: String, after: Long): Long? {
        var jump = 1L
        while (jump < MAX_JUMP) {
            val from = (if (after == Long.MIN_VALUE) 0 else after) + jump
            val found = runCatching { firstRowAfter(old, table, from) }
            // a damaged part again: further on
            if (found.isSuccess) return found.getOrNull()
            jump *= 2
        }
        return null
    }

    /** The first row past [from]; null when there is none. Fails where SQLite meets a damaged part. */
    private fun firstRowAfter(old: Connection, table: String, from: Long): Long? {
        val sql = "SELECT rowid FROM ${quoted(table)} WHERE rowid > ? ORDER BY rowid LIMIT 1"
        return old.prepareStatement(sql).use { select ->
            select.setLong(1, from)
            select.executeQuery().use { rows -> if (rows.next()) rows.getLong(1) else null }
        }
    }

    /** Rows whose parent was lost, left out; the tables they were in. */
    private fun leaveOutOrphans(connection: Connection): Set<String> {
        val cut = mutableSetOf<String>()
        repeat(MAX_ORPHAN_ROUNDS) {
            val orphans = connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA foreign_key_check").use { rows ->
                    buildList { while (rows.next()) add(rows.getString("table") to rows.getLong("rowid")) }
                }
            }
            if (orphans.isEmpty()) return cut
            for ((table, rowId) in orphans.distinct()) {
                connection.prepareStatement("DELETE FROM ${quoted(table)} WHERE rowid = ?").use {
                    it.setLong(1, rowId)
                    it.executeUpdate()
                }
                cut += table
            }
        }
        return cut
    }

    private fun quoted(name: String) = "\"" + name.replace("\"", "\"\"") + "\""

    private companion object {
        /** Ends the name of a new database while it is made, and when it is whole but not in its place yet. */
        const val MAKING = ".making"
        const val READY = ".ready"

        /** How far past a damaged part rows are looked for. */
        const val MAX_JUMP = 1L shl 40

        /** Leaving a row out can leave its own children without a parent: so many rounds at most. */
        const val MAX_ORPHAN_ROUNDS = 10
    }
}

private fun move(from: File, to: File) {
    try {
        Files.move(from.toPath(), to.toPath())
    } catch (e: IOException) {
        throw IOException("${from.name} couldn't be moved to ${to.path}", e)
    }
}
