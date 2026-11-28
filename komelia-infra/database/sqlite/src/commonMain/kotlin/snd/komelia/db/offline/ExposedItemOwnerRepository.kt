// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.select
import snd.komelia.db.ExposedRepository
import snd.komelia.db.offline.tables.OfflineBookTable
import snd.komelia.db.offline.tables.OfflineLibraryTable
import snd.komelia.db.offline.tables.OfflineSeriesTable
import snd.komelia.offline.server.ItemOwnerRepository
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.series.KomgaSeriesId

/** Given the read-only database: a lookup never waits for a sync that is writing. */
class ExposedItemOwnerRepository(database: Database) : ExposedRepository(database), ItemOwnerRepository {
    private val owner = OfflineLibraryTable.mediaServerId

    override suspend fun serverOfLibrary(id: KomgaLibraryId) = transaction {
        OfflineLibraryTable.select(owner).where { OfflineLibraryTable.id.eq(id.value) }
            .firstOrNull()?.get(owner)?.let { OfflineMediaServerId(it) }
    }

    override suspend fun serverOfSeries(id: KomgaSeriesId) = transaction {
        OfflineSeriesTable.join(
            OfflineLibraryTable, org.jetbrains.exposed.v1.core.JoinType.INNER,
            OfflineSeriesTable.libraryId, OfflineLibraryTable.id,
        ).select(owner).where { OfflineSeriesTable.id.eq(id.value) }
            .firstOrNull()?.get(owner)?.let { OfflineMediaServerId(it) }
    }

    override suspend fun serverOfBook(id: KomgaBookId) = transaction {
        OfflineBookTable.join(
            OfflineLibraryTable, org.jetbrains.exposed.v1.core.JoinType.INNER,
            OfflineBookTable.libraryId, OfflineLibraryTable.id,
        ).select(owner).where { OfflineBookTable.id.eq(id.value) }
            .firstOrNull()?.get(owner)?.let { OfflineMediaServerId(it) }
    }
}
