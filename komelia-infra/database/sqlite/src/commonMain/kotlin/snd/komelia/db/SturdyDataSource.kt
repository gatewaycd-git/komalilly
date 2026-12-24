// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import org.sqlite.SQLiteDataSource
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource

/**
 * fork (19 Dec, disk full): SQLite's connections, kept in a transaction after every error.
 *
 * On some errors (a full disk among them) SQLite ends the open transaction by itself. sqlite-jdbc doesn't notice:
 * its rollback() then fails with "no transaction is active" and so never begins the next transaction. Every later
 * write on that connection ran outside a transaction: each statement went in at once, and the commit after it failed.
 * Exposed took that for a failed try and wrote the row again, which then broke the table's unique key. The app's
 * database refused every write until the app was started again, even after room was made.
 *
 * [SturdyConnection] begins the next transaction itself when that happens.
 */
internal class SturdyDataSource(private val inner: SQLiteDataSource) : DataSource by inner {
    override fun getConnection(): Connection = sturdy(inner.connection)

    override fun getConnection(username: String?, password: String?): Connection =
        sturdy(inner.getConnection(username, password))

    private fun sturdy(connection: Connection): Connection {
        PlainText.teach(connection)
        return SturdyConnection(connection)
    }
}

internal class SturdyConnection(private val inner: Connection) : Connection by inner {

    override fun rollback() {
        try {
            inner.rollback()
        } catch (e: SQLException) {
            if (!e.saysNoTransaction()) throw e
            // SQLite has rolled back already, which is what was asked; only the next transaction is missing
            beginAgain()
        }
    }

    override fun commit() {
        try {
            inner.commit()
        } catch (e: SQLException) {
            if (!e.saysNoTransaction()) throw e
            beginAgain()
            // what was written may or may not have gone in: the caller is told the commit failed
            throw e
        }
    }

    /**
     * The driver's own way of beginning a transaction, with its own kind (IMMEDIATE where set): auto-commit on, then
     * off again. On the way on, the driver sends "commit", which SQLite refuses with "no transaction is active" too:
     * that one is expected, and the switch is made all the same.
     */
    private fun beginAgain() {
        try {
            inner.autoCommit = true
        } catch (e: SQLException) {
            if (!e.saysNoTransaction()) throw e
        }
        inner.autoCommit = false
    }

    private fun SQLException.saysNoTransaction() = message?.contains("no transaction is active") == true
}
