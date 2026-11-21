// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.settings

import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.EpubReaderSettings
import snd.komelia.db.ExposedRepository
import snd.komelia.db.DEFAULT_BOOK_ID
import snd.komelia.db.tables.EpubReaderSettingsTable
import snd.komelia.settings.model.EpubReaderType

class ExposedEpubReaderSettingsRepository(database: Database) : ExposedRepository(database) {

    suspend fun get(): EpubReaderSettings? {
        return transaction {
            EpubReaderSettingsTable.selectAll()
                .where { EpubReaderSettingsTable.bookId.eq(DEFAULT_BOOK_ID) }
                .firstOrNull()
                ?.let {
                    EpubReaderSettings(
                        readerType = EpubReaderType.valueOf(it[EpubReaderSettingsTable.readerType]),
                        komgaReaderSettings = it[EpubReaderSettingsTable.komgaSettingsJson],
                        ttsuReaderSettings = it[EpubReaderSettingsTable.ttsuSettingsJson]
                    )
                }
        }
    }

    suspend fun save(settings: EpubReaderSettings) {
        transaction {
            EpubReaderSettingsTable.upsert {
                it[bookId] = DEFAULT_BOOK_ID
                it[readerType] = settings.readerType.name
                it[komgaSettingsJson] = settings.komgaReaderSettings
                it[ttsuSettingsJson] = settings.ttsuReaderSettings
            }
        }
    }
}