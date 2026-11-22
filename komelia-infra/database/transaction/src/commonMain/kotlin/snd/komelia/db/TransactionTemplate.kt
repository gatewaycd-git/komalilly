// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

interface TransactionTemplate {
    suspend fun <T> execute(statement: suspend () -> T): T

    companion object {
        /** fork: runs the statement as it is, no transaction (for callers that may not be given one, like tests) */
        val NONE: TransactionTemplate = object : TransactionTemplate {
            override suspend fun <T> execute(statement: suspend () -> T): T = statement()
        }
    }
}
