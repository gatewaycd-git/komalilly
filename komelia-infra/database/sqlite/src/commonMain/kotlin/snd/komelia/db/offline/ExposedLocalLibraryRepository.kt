// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.tables.LocalLibraryTable
import snd.komelia.offline.local.model.LocalLibrary
import snd.komelia.offline.local.model.LocalLibraryStatus
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komga.client.library.KomgaLibraryId
import kotlin.time.Instant

class ExposedLocalLibraryRepository(database: Database) : ExposedRepository(database), LocalLibraryRepository {
    private val table = LocalLibraryTable

    override suspend fun save(library: LocalLibrary) {
        transaction {
            table.upsert {
                it[table.libraryId] = library.libraryId.value
                it[table.folder] = library.folder
                it[table.addedDate] = library.addedDate.toEpochMilliseconds()
                it[table.lastScanDate] = library.lastScanDate?.toEpochMilliseconds()
                it[table.status] = library.status.name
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

    private fun ResultRow.toModel() = LocalLibrary(
        libraryId = KomgaLibraryId(this[table.libraryId]),
        folder = this[table.folder],
        addedDate = Instant.fromEpochMilliseconds(this[table.addedDate]),
        lastScanDate = this[table.lastScanDate]?.let { Instant.fromEpochMilliseconds(it) },
        status = runCatching { LocalLibraryStatus.valueOf(this[table.status]) }.getOrDefault(LocalLibraryStatus.READY),
    )
}
