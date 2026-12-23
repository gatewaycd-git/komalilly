// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.tables.LocalLibraryGroupTable
import snd.komelia.db.offline.tables.LocalLibraryTable
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryGroup
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Instant

class ExposedLocalLibraryRepository(database: Database) : ExposedRepository(database), LocalLibraryRepository {
    private val table = LocalLibraryTable
    private val groups = LocalLibraryGroupTable

    override suspend fun save(library: LocalLibrary) {
        transaction {
            table.upsert {
                it[table.libraryId] = library.libraryId.value
                it[table.folder] = library.folder
                it[table.addedDate] = library.addedDate.toEpochMilliseconds()
                it[table.lastScanDate] = library.lastScanDate?.toEpochMilliseconds()
                it[table.status] = library.status.name
                it[table.groupId] = library.groupId
                it[table.rootFilesOnly] = library.rootFilesOnly
            }
        }
    }

    override suspend fun setColour(libraryId: KomgaLibraryId, colour: Long?) {
        transaction {
            table.update({ table.libraryId.eq(libraryId.value) }) { it[table.colour] = colour }
        }
    }

    override suspend fun saveScan(
        libraryId: KomgaLibraryId,
        folder: String,
        status: LocalLibraryStatus,
        scannedAt: Instant?,
    ) {
        transaction {
            table.update({ table.libraryId.eq(libraryId.value).and(table.folder.eq(folder)) }) {
                it[table.status] = status.name
                if (scannedAt != null) it[table.lastScanDate] = scannedAt.toEpochMilliseconds()
            }
        }
    }

    override suspend fun find(libraryId: KomgaLibraryId): LocalLibrary? = transaction {
        table.selectAll().where { table.libraryId.eq(libraryId.value) }.firstOrNull()?.toModel()
    }

    override suspend fun findByFolder(folder: String): LocalLibrary? = transaction {
        table.selectAll().where { table.folder.eq(folder) }.firstOrNull()?.toModel()
    }

    override suspend fun findAll(): List<LocalLibrary> = transaction {
        table.selectAll().map { it.toModel() }
    }

    override suspend fun delete(libraryId: KomgaLibraryId) {
        transaction {
            table.deleteWhere { table.libraryId.eq(libraryId.value) }
        }
    }

    override suspend fun saveGroup(group: LocalLibraryGroup) {
        transaction {
            groups.upsert {
                it[groups.id] = group.id
                it[groups.folder] = group.folder
                it[groups.addedDate] = group.addedDate.toEpochMilliseconds()
                it[groups.lastScanDate] = group.lastScanDate?.toEpochMilliseconds()
                it[groups.status] = group.status.name
            }
        }
    }

    override suspend fun setGroupLook(id: String, name: String?, colour: Long?) {
        transaction {
            groups.update({ groups.id.eq(id) }) {
                it[groups.name] = name
                it[groups.colour] = colour
            }
        }
    }

    override suspend fun saveGroupScan(
        id: String,
        folder: String,
        status: LocalLibraryStatus?,
        scannedAt: Instant?,
    ) {
        if (status == null && scannedAt == null) return
        transaction {
            groups.update({ groups.id.eq(id).and(groups.folder.eq(folder)) }) {
                if (status != null) it[groups.status] = status.name
                if (scannedAt != null) it[groups.lastScanDate] = scannedAt.toEpochMilliseconds()
            }
        }
    }

    override suspend fun findGroup(id: String): LocalLibraryGroup? = transaction {
        groups.selectAll().where { groups.id.eq(id) }.firstOrNull()?.toGroup()
    }

    override suspend fun findAllGroups(): List<LocalLibraryGroup> = transaction {
        groups.selectAll().map { it.toGroup() }
    }

    override suspend fun deleteGroup(id: String) {
        transaction {
            groups.deleteWhere { groups.id.eq(id) }
        }
    }

    private fun ResultRow.toGroup() = LocalLibraryGroup(
        id = this[groups.id],
        folder = this[groups.folder],
        addedDate = Instant.fromEpochMilliseconds(this[groups.addedDate]),
        lastScanDate = this[groups.lastScanDate]?.let { Instant.fromEpochMilliseconds(it) },
        status = runCatching { LocalLibraryStatus.valueOf(this[groups.status]) }.getOrDefault(LocalLibraryStatus.READY),
        name = this[groups.name],
        colour = this[groups.colour],
    )

    private fun ResultRow.toModel() = LocalLibrary(
        libraryId = KomgaLibraryId(this[table.libraryId]),
        folder = this[table.folder],
        addedDate = Instant.fromEpochMilliseconds(this[table.addedDate]),
        lastScanDate = this[table.lastScanDate]?.let { Instant.fromEpochMilliseconds(it) },
        status = runCatching { LocalLibraryStatus.valueOf(this[table.status]) }.getOrDefault(LocalLibraryStatus.READY),
        groupId = this[table.groupId],
        rootFilesOnly = this[table.rootFilesOnly],
        colour = this[table.colour],
    )
}
