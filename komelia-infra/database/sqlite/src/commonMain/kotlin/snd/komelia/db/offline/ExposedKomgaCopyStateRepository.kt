// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.tables.KomgaCopyTable
import snd.komelia.offline.komgacopy.KomgaCopyState
import snd.komelia.offline.komgacopy.KomgaCopyStateRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import kotlin.time.Instant

class ExposedKomgaCopyStateRepository(database: Database) : ExposedRepository(database), KomgaCopyStateRepository {
    private val table = KomgaCopyTable

    override suspend fun find(serverId: OfflineMediaServerId): KomgaCopyState? = transaction {
        table.selectAll().where { table.serverId.eq(serverId.value) }.firstOrNull()?.toModel()
    }

    override suspend fun save(state: KomgaCopyState) {
        transaction {
            table.upsert {
                it[table.serverId] = state.serverId.value
                it[table.fullSyncDate] = state.fullSyncDate?.toEpochMilliseconds()
                it[table.catchUpDate] = state.catchUpDate?.toEpochMilliseconds()
                it[table.existenceCheckDate] = state.existenceCheckDate?.toEpochMilliseconds()
            }
        }
    }

    override suspend fun deleteAll() {
        transaction { table.deleteAll() }
    }

    override suspend fun delete(serverId: OfflineMediaServerId) {
        transaction { table.deleteWhere { table.serverId.eq(serverId.value) } }
    }

    private fun ResultRow.toModel() = KomgaCopyState(
        serverId = OfflineMediaServerId(this[table.serverId]),
        fullSyncDate = this[table.fullSyncDate]?.let { Instant.fromEpochMilliseconds(it) },
        catchUpDate = this[table.catchUpDate]?.let { Instant.fromEpochMilliseconds(it) },
        existenceCheckDate = this[table.existenceCheckDate]?.let { Instant.fromEpochMilliseconds(it) },
    )
}
