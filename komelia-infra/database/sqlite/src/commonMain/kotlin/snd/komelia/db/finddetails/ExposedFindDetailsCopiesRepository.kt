// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.finddetails

import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.tables.FindDetailsCopiesTable
import snd.komelia.finder.FindDetailsCopiesRepository

class ExposedFindDetailsCopiesRepository(
    database: Database,
) : ExposedRepository(database), FindDetailsCopiesRepository {

    override suspend fun get(server: String, seriesId: String, kind: String): String? = transaction {
        FindDetailsCopiesTable.selectAll()
            .where {
                FindDetailsCopiesTable.server.eq(server) and FindDetailsCopiesTable.seriesId.eq(seriesId) and
                    FindDetailsCopiesTable.kind.eq(kind)
            }
            .firstOrNull()
            ?.get(FindDetailsCopiesTable.copy)
    }

    override suspend fun put(server: String, seriesId: String, kind: String, copy: String) {
        transaction {
            FindDetailsCopiesTable.upsert {
                it[FindDetailsCopiesTable.server] = server
                it[FindDetailsCopiesTable.seriesId] = seriesId
                it[FindDetailsCopiesTable.kind] = kind
                it[FindDetailsCopiesTable.copy] = copy
            }
        }
    }

    override suspend fun delete(server: String, seriesId: String, kind: String) {
        transaction {
            FindDetailsCopiesTable.deleteWhere {
                FindDetailsCopiesTable.server.eq(server) and FindDetailsCopiesTable.seriesId.eq(seriesId) and
                    FindDetailsCopiesTable.kind.eq(kind)
            }
        }
    }
}
