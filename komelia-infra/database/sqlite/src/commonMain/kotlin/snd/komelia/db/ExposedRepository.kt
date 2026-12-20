// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.InternalApi
import org.jetbrains.exposed.v1.core.Transaction
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

abstract class ExposedRepository(
    private val database: Database,
) {
    @OptIn(InternalApi::class)
    protected suspend fun <T> transaction(statement: Transaction.() -> T): T {
        return withContext(Dispatchers.IO + NonCancellable) {
            try {
                suspendTransaction(db = database, statement = statement)
            } catch (e: Exception) {
                // fork (19 Dec): a damaged database is noted, and the next start offers to repair it
                DamageNotes.noticed(database, e)
                throw e
            }
        }
    }
}