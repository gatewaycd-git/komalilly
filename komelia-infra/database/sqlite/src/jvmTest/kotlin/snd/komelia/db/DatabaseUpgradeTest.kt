// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import org.flywaydb.core.Flyway
import org.flywaydb.core.api.MigrationVersion
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import snd.komelia.db.migrations.AppMigrations
import snd.komelia.db.migrations.MigrationResourcesProvider
import snd.komelia.db.migrations.OfflineMigrations
import java.io.File
import java.sql.Connection
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * fork (19 Dec, the user: upgrades first): a database left at each earlier version, with rows in every table, opened
 * the way the app opens it on start. Every migration after that version runs on real rows, and none may fail or lose
 * them, but for the ones listed in [EMPTIED_ON_PURPOSE] with their reason. Nothing of an older app is needed: the
 * database at version N is what the migrations up to N make.
 */
class DatabaseUpgradeTest {
    private val temp: File = createTempDirectory("komalilly-upgrade-test").toFile()

    @AfterTest
    fun cleanup() {
        temp.deleteRecursively()
        temp.deleteOnExit()
    }

    private class Kind(val name: String, val file: String, val migrations: () -> MigrationResourcesProvider)

    private val kinds = listOf(
        Kind("app", "komelia.sqlite", ::AppMigrations),
        Kind("offline", "offline.sqlite", ::OfflineMigrations),
    )

    private fun versions(kind: Kind): List<Int> =
        kind.migrations().getResources("V", arrayOf(".sql"))
            .map { it.filename.removePrefix("V").substringBefore("__").toInt() }
            .sorted()

    private fun dataSource(file: File) = SQLiteDataSource(SQLiteConfig().apply { enforceForeignKeys(true) })
        .apply { url = "jdbc:sqlite:${file.path}" }

    @Test
    fun appDatabaseUpgradesFromEveryEarlierVersionWithItsRows() = upgradesFromEveryVersion(kinds[0])

    @Test
    fun offlineDatabaseUpgradesFromEveryEarlierVersionWithItsRows() = upgradesFromEveryVersion(kinds[1])

    private fun upgradesFromEveryVersion(kind: Kind) {
        val all = versions(kind)
        val problems = mutableListOf<String>()
        for (version in all.dropLast(1)) {
            val folder = File(temp, "${kind.name}-v$version").apply { mkdirs() }
            val file = File(folder, kind.file)
            val provider = kind.migrations()
            Flyway.configure().dataSource(dataSource(file)).resourceProvider(provider)
                .javaMigrationClassProvider(provider).target(MigrationVersion.fromVersion("$version"))
                .callbacks(*migrationCallbacks(provider)).loggers("slf4j").load().migrate()

            val (before, unfilled) = dataSource(file).connection.use { fill(it) }
            unfilled.forEach { problems += "v$version: couldn't put a row in $it" }

            // as the app opens it on start: the later migrations run
            val opened = runCatching { KomeliaDatabase(folder.path) }
            if (opened.isFailure) {
                problems += "v$version: the app couldn't open it: ${opened.exceptionOrNull()?.let(::causeText)}"
                continue
            }
            val after = dataSource(file).connection.use { counts(it) }
            for ((table, rows) in before) {
                val left = after[table]
                val allowed = EMPTIED_ON_PURPOSE[kind.name + "." + table]
                when {
                    allowed != null && allowed.first in (version + 1)..all.last() -> Unit
                    left == null -> problems += "v$version: table $table is gone after the upgrade"
                    left < rows -> problems += "v$version: $table had $rows rows, $left after the upgrade"
                }
            }
        }
        if (problems.isNotEmpty()) fail("${kind.name} database upgrades:\n" + problems.joinToString("\n"))
    }

    /** The first cause's class and message: what went wrong, for whoever reads the failure. */
    private fun causeText(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.toList()
        val root = chain.last()
        // Flyway names the migration that failed
        val scriptName = Regex("V\\d+__[A-Za-z0-9_]+\\.sql")
        val script = chain.firstNotNullOfOrNull { scriptName.find(it.message.orEmpty())?.value }
        return "${script ?: "?"}: ${root::class.simpleName}: ${root.message}"
    }

    private fun tables(c: Connection): List<String> = c.createStatement().use { s ->
        s.executeQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name <> 'flyway_schema_history'"
        ).use { r -> buildList { while (r.next()) add(r.getString(1)) } }
    }

    private fun counts(c: Connection): Map<String, Int> = tables(c).associateWith { table ->
        c.createStatement().use { s ->
            s.executeQuery("SELECT count(*) FROM \"$table\"").use { it.next(); it.getInt(1) }
        }
    }

    private class Column(val name: String, val type: String, val notNull: Boolean, val pk: Int)
    private class ForeignKey(val from: String, val table: String, val to: String?)

    private fun columns(c: Connection, table: String) = c.createStatement().use { s ->
        s.executeQuery("PRAGMA table_info(\"$table\")").use { r ->
            buildList {
                while (r.next()) {
                    val type = r.getString("type").uppercase()
                    add(Column(r.getString("name"), type, r.getInt("notnull") == 1, r.getInt("pk")))
                }
            }
        }
    }

    private fun foreignKeys(c: Connection, table: String) = c.createStatement().use { s ->
        s.executeQuery("PRAGMA foreign_key_list(\"$table\")").use { r ->
            buildList { while (r.next()) add(ForeignKey(r.getString("from"), r.getString("table"), r.getString("to"))) }
        }
    }

    /**
     * Rows in every table, parents before children, each column a value of its type (a foreign key: a parent's). Gives
     * the rows each table has, and the tables nothing could be put in.
     */
    private fun fill(c: Connection): Pair<Map<String, Int>, List<String>> {
        val tables = tables(c)
        val keys = tables.associateWith { foreignKeys(c, it) }
        val ordered = mutableListOf<String>()
        fun visit(table: String, path: Set<String>) {
            if (table in ordered || table in path) return
            keys[table].orEmpty().forEach { if (it.table in keys) visit(it.table, path + table) }
            ordered += table
        }
        tables.forEach { visit(it, emptySet()) }

        val unfilled = mutableListOf<String>()
        for (table in ordered) {
            val cols = columns(c, table)
            val fks = keys.getValue(table).associateBy { it.from }
            var put = 0
            // a settings table, keyed on "version", has one row in real use: version 1
            val settings = cols.singleOrNull { it.pk > 0 }?.name.equals("version", ignoreCase = true)
            for (row in 1..(if (settings) 1 else ROWS)) {
                if (insert(c, table, cols, fks, row)) put++
            }
            if (put == 0) unfilled += table
        }
        return counts(c) to unfilled
    }

    private fun insert(
        c: Connection,
        table: String,
        cols: List<Column>,
        fks: Map<String, ForeignKey>,
        row: Int,
    ): Boolean {
        val values = cols.map { col -> fks[col.name]?.let { parentKey(c, it, row) } ?: valueOfType(table, col, row) }
        val names = cols.joinToString { "\"${it.name}\"" }
        val sql = "INSERT INTO \"$table\" ($names) VALUES (${cols.joinToString { "?" }})"
        return runCatching {
            c.prepareStatement(sql).use { st ->
                values.forEachIndexed { i, v -> st.setObject(i + 1, v) }
                st.executeUpdate()
            }
        }.isSuccess
    }

    /** The key of a parent row for row [row]: the parent's row of that number, else its first. */
    private fun parentKey(c: Connection, fk: ForeignKey, row: Int): Any? {
        val select = "SELECT \"${fk.to ?: "rowid"}\" FROM \"${fk.table}\" LIMIT 1"
        return keyAt(c, "$select OFFSET ${row - 1}") ?: keyAt(c, select)
    }

    private fun keyAt(c: Connection, sql: String): Any? =
        c.createStatement().use { s -> s.executeQuery(sql).use { r -> if (r.next()) r.getObject(1) else null } }

    /** A value of [col]'s type for row [row], distinct per row. */
    private fun valueOfType(table: String, col: Column, row: Int): Any {
        val type = col.type
        return when {
            "INT" in type || "BOOL" in type -> if (col.pk > 0) row else row % 2
            "REAL" in type || "FLOA" in type || "DOUB" in type || "NUM" in type || "DEC" in type -> row + 0.5
            "BLOB" in type -> byteArrayOf(row.toByte())
            else -> "$table-${col.name}-$row"
        }
    }

    @Test
    fun theListOfTablesEmptiedOnPurposeNamesRealOnes() {
        // a reason that no longer matches anything would hide a new loss
        assertTrue(EMPTIED_ON_PURPOSE.values.all { it.second.isNotBlank() })
        val named = EMPTIED_ON_PURPOSE.keys.filter { it.startsWith("app.") || it.startsWith("offline.") }
        assertEquals(EMPTIED_ON_PURPOSE.keys, named.toSet())
    }

    private companion object {
        const val ROWS = 3

        /** "database.table" to the migration that empties or drops it on purpose, and why. */
        const val OLD_CACHE = "V12 drops upstream's old Komga cache; the offline database holds downloads since"

        val EMPTIED_ON_PURPOSE: Map<String, Pair<Int, String>> = listOf(
            "KomgaBook",
            "KomgaBookMetadata",
            "KomgaBookMetadataAggregation",
            "KomgaBookMetadataAggregationAuthor",
            "KomgaBookMetadataAggregationTag",
            "KomgaBookMetadataAuthor",
            "KomgaBookMetadataLink",
            "KomgaBookMetadataTag",
            "KomgaCollection",
            "KomgaCollectionSeries",
            "KomgaSeries",
            "KomgaSeriesMetadata",
            "KomgaSeriesMetadataAlternateTitle",
            "KomgaSeriesMetadataGenre",
            "KomgaSeriesMetadataLink",
            "KomgaSeriesMetadataSharing",
            "KomgaSeriesMetadataTag",
        ).associate { "app.$it" to (12 to OLD_CACHE) }
    }
}
