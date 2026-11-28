// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.tables.OfflineMediaServerTable
import snd.komelia.db.offline.tables.OfflineUserTable
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.server.repository.OfflineMediaServerRepository
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

class ExposedOfflineMediaServerRepository(
    database: Database
) : ExposedRepository(database), OfflineMediaServerRepository {
    private val serverTable = OfflineMediaServerTable

    override suspend fun save(server: OfflineMediaServer) {
        transaction {
            // only id and address: the upsert leaves the name, colour and sign-in as they are
            serverTable.upsert {
                it[serverTable.id] = server.id.value
                it[serverTable.url] = server.url
            }
        }
    }

    override suspend fun setLook(id: OfflineMediaServerId, name: String?, colour: Long?) {
        transaction {
            serverTable.update({ serverTable.id.eq(id.value) }) {
                it[serverTable.name] = name
                it[serverTable.colour] = colour
            }
        }
    }

    override suspend fun setSignIn(
        id: OfflineMediaServerId,
        username: String?,
        signedIn: Boolean,
        lastUsedDate: Instant?
    ) {
        transaction {
            serverTable.update({ serverTable.id.eq(id.value) }) {
                it[serverTable.username] = username
                it[serverTable.signedIn] = signedIn
                it[serverTable.lastUsedDate] = lastUsedDate?.toEpochMilliseconds()
            }
        }
    }

    override suspend fun setDataSyncDate(id: OfflineMediaServerId, date: Instant) {
        transaction {
            serverTable.update({ serverTable.id.eq(id.value) }) { it[dataSyncDate] = date.epochSeconds }
        }
    }

    override suspend fun setReadProgressSyncDate(id: OfflineMediaServerId, date: Instant) {
        transaction {
            serverTable.update({ serverTable.id.eq(id.value) }) { it[readProgressSyncDate] = date.epochSeconds }
        }
    }

    override suspend fun setPlainHttpAllowed(id: OfflineMediaServerId, allowed: Boolean) {
        transaction {
            serverTable.update({ serverTable.id.eq(id.value) }) { it[plainHttpAllowed] = allowed }
        }
    }

    override suspend fun get(id: OfflineMediaServerId): OfflineMediaServer {
        return find(id) ?: throw IllegalStateException("server id $id is not found")
    }

    override suspend fun find(id: OfflineMediaServerId): OfflineMediaServer? {
        return transaction {
            serverTable.selectAll()
                .where { serverTable.id.eq(id.value) }
                .firstOrNull()
                ?.toModel()
        }
    }

    override suspend fun findAll(): List<OfflineMediaServer> {
        return transaction {
            serverTable
                .selectAll()
                .map { it.toModel() }
        }
    }

    override suspend fun findByUrl(url: String): OfflineMediaServer? {
        return transaction {
            serverTable.selectAll()
                .where { serverTable.url.eq(url) }
                .firstOrNull()
                ?.toModel()
        }
    }

    override suspend fun findByUserId(userId: KomgaUserId): OfflineMediaServer? {
        return transaction {
            serverTable
                .join(
                    otherTable = OfflineUserTable,
                    joinType = JoinType.LEFT,
                    onColumn = serverTable.id,
                    otherColumn = OfflineUserTable.serverId,
                )
                .select(serverTable.columns)
                .where { OfflineUserTable.id.eq(userId.value) }
                .firstOrNull()
                ?.toModel()
        }
    }

    override suspend fun delete(id: OfflineMediaServerId) {
        transaction {
            serverTable.deleteWhere { serverTable.id.eq(id.value) }
        }
    }

    private fun ResultRow.toModel() = OfflineMediaServer(
        id = OfflineMediaServerId(this[serverTable.id]),
        url = this[serverTable.url],
        name = this[serverTable.name],
        colour = this[serverTable.colour],
        username = this[serverTable.username],
        signedIn = this[serverTable.signedIn],
        lastUsedDate = this[serverTable.lastUsedDate]?.let { Instant.fromEpochMilliseconds(it) },
        dataSyncDate = this[serverTable.dataSyncDate]?.let { Instant.fromEpochSeconds(it) },
        readProgressSyncDate = this[serverTable.readProgressSyncDate]?.let { Instant.fromEpochSeconds(it) },
        plainHttpAllowed = this[serverTable.plainHttpAllowed],
    )
}