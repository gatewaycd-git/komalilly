// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.io.File
import java.sql.Connection
import java.sql.SQLException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * fork (19 Dec): SQLite ending a transaction by itself (as on a full disk, see DiskFullTest) is played here by a
 * ROLLBACK sent past the driver, which leaves the driver the same way: sure it is in a transaction that isn't there.
 */
class SturdyConnectionTest {
    private val folder: File = createTempDirectory("komalilly-sturdy").toFile()
    private val source = SQLiteDataSource(
        SQLiteConfig().apply { transactionMode = SQLiteConfig.TransactionMode.IMMEDIATE }
    ).apply { url = "jdbc:sqlite:${File(folder, "test.sqlite").path}" }

    @AfterTest
    fun cleanup() {
        folder.deleteRecursively()
    }

    private fun Connection.ready(): Connection = apply {
        createStatement().use { it.execute("CREATE TABLE IF NOT EXISTS t(id TEXT PRIMARY KEY)") }
        autoCommit = false
    }

    private fun Connection.endedBySqlite() = createStatement().use { it.execute("ROLLBACK") }

    private fun Connection.rows(): Int =
        createStatement().use { s -> s.executeQuery("SELECT count(*) FROM t").use { it.next(); it.getInt(1) } }

    @Test
    fun theDriverAloneIsLeftWithoutATransaction() {
        source.connection.ready().use { connection ->
            connection.endedBySqlite()
            val refused = assertFailsWith<SQLException> { connection.rollback() }
            assertTrue("no transaction is active" in refused.message.orEmpty(), refused.message)
        }
    }

    @Test
    fun aSturdyConnectionBeginsTheNextTransactionItself() {
        SturdyDataSource(source).connection.ready().use { connection ->
            connection.endedBySqlite()
            connection.rollback()    // nothing was left to roll back: not an error

            connection.createStatement().use { it.execute("INSERT INTO t VALUES ('a')") }
            connection.rollback()
            assertEquals(0, connection.rows(), "the write was in a transaction, and rolled back with it")

            connection.createStatement().use { it.execute("INSERT INTO t VALUES ('b')") }
            connection.commit()
            assertEquals(1, connection.rows())
        }
    }

    @Test
    fun aCommitWithNoTransactionStillSaysItFailedAndTheNextOneWorks() {
        SturdyDataSource(source).connection.ready().use { connection ->
            connection.endedBySqlite()
            assertFailsWith<SQLException> { connection.commit() }

            connection.createStatement().use { it.execute("INSERT INTO t VALUES ('c')") }
            connection.rollback()
            assertEquals(0, connection.rows(), "back in a transaction")
        }
    }

    @Test
    fun otherErrorsPassThroughUntouched() {
        SturdyDataSource(source).connection.ready().use { connection ->
            connection.createStatement().use { it.execute("INSERT INTO t VALUES ('d')") }
            val refused = assertFailsWith<SQLException> {
                connection.createStatement().use { it.execute("INSERT INTO t VALUES ('d')") }
            }
            assertTrue("UNIQUE" in refused.message.orEmpty(), refused.message)
            connection.rollback()
            assertEquals(0, connection.rows())
        }
    }
}
