// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.migrations

import io.github.oshai.kotlinlogging.KotlinLogging
import org.flywaydb.core.api.callback.Callback
import org.flywaydb.core.api.callback.Context
import org.flywaydb.core.api.callback.Event
import java.sql.Connection
import java.sql.SQLException

private val logger = KotlinLogging.logger("snd.komelia.db.migrations.OldKomgaCache")

/**
 * fork (19 Dec, found by DatabaseUpgradeTest): V12 drops the old Komga cache tables, parents before children. With
 * foreign keys on, dropping a parent that still has child rows fails, so a database with rows in that cache could never
 * be opened again (an old Komelia's, copied over on the desktop). Just before V12 runs, their rows are deleted,
 * children first: V12 drops the tables the moment after, so nothing is lost. V12 itself can't change: Flyway refuses
 * a migration that differs from the one already applied.
 */
object OldKomgaCache : Callback {
    private const val DROPPING_VERSION = "12"

    /** The tables V12 drops. */
    private val TABLES = listOf(
        "KomgaBook", "KomgaBookMetadata", "KomgaBookMetadataAggregation", "KomgaBookMetadataAggregationAuthor",
        "KomgaBookMetadataAggregationTag", "KomgaBookMetadataAuthor", "KomgaBookMetadataLink", "KomgaBookMetadataTag",
        "KomgaCollection", "KomgaCollectionSeries", "KomgaSeries", "KomgaSeriesMetadata",
        "KomgaSeriesMetadataAlternateTitle", "KomgaSeriesMetadataGenre", "KomgaSeriesMetadataLink",
        "KomgaSeriesMetadataSharing", "KomgaSeriesMetadataTag",
    )

    override fun supports(event: Event, context: Context?): Boolean =
        event == Event.BEFORE_EACH_MIGRATE && context?.migrationInfo?.version?.version == DROPPING_VERSION

    override fun canHandleInTransaction(event: Event, context: Context?): Boolean = true

    override fun handle(event: Event, context: Context) = emptyCache(context.connection)

    override fun getCallbackName(): String = "OldKomgaCache"

    /**
     * Deletes the rows of every table there is of [TABLES], round after round: one whose rows are still a parent's
     * fails, and goes once its children are gone.
     */
    internal fun emptyCache(connection: Connection) {
        var left = TABLES.filter { exists(connection, it) }
        repeat(TABLES.size) {
            if (left.isEmpty()) return
            left = left.filterNot { table ->
                try {
                    connection.createStatement().use { it.executeUpdate("DELETE FROM \"$table\"") }
                    true
                } catch (e: SQLException) {
                    // still a parent of rows not deleted yet: the next round
                    logger.debug { "$table waits for its children: ${e.message}" }
                    false
                }
            }
        }
        if (left.isNotEmpty()) logger.warn { "Couldn't empty the old Komga cache tables $left before V12" }
    }

    private fun exists(connection: Connection, table: String): Boolean =
        connection.prepareStatement("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?").use { s ->
            s.setString(1, table)
            s.executeQuery().use { it.next() }
        }
}
