// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.upsert
import snd.komelia.db.ExposedRepository
import snd.komelia.db.OfflineSettings
import snd.komelia.db.offline.tables.OfflineSettingsTable
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.OfflineUser
import snd.komga.client.user.KomgaUserId
import kotlin.time.Instant

class ExposedOfflineSettingsRepository(database: Database) : ExposedRepository(database) {

    suspend fun get(): OfflineSettings? {
        return transaction {
            OfflineSettingsTable.selectAll()
                .firstOrNull()
                ?.toOfflineSettings()
        }
    }

    suspend fun save(settings: OfflineSettings) {
        transaction {
            OfflineSettingsTable.upsert {
                it[version] = 1
                it[OfflineSettingsTable.isOfflineModeEnabled] = settings.isOfflineModeEnabled
                it[OfflineSettingsTable.userId] = settings.userId.value
                it[OfflineSettingsTable.serverId] = settings.serverId?.value
                it[OfflineSettingsTable.downloadDirectory] = settings.downloadDirectory.toString()
                it[OfflineSettingsTable.readProgressSyncDate] = settings.readProgressSyncDate?.epochSeconds
                it[OfflineSettingsTable.dataSyncDate] = settings.dataSyncDate?.epochSeconds
                it[OfflineSettingsTable.preferLocalContent] = settings.preferLocalContent
                it[OfflineSettingsTable.serverUnreachableTimeout] = settings.serverUnreachableTimeoutSeconds
                it[OfflineSettingsTable.autoOfflineOnStartup] = settings.autoOfflineOnStartup
                it[OfflineSettingsTable.checkOutdatedDownloads] = settings.checkOutdatedDownloads
                it[OfflineSettingsTable.wifiOnlyDownloads] = settings.wifiOnlyDownloads
                it[OfflineSettingsTable.moveDownloadsOnLocationChange] = settings.moveDownloadsOnLocationChange
                it[OfflineSettingsTable.keepNextEnabled] = settings.keepNextEnabled
                it[OfflineSettingsTable.komgaCopyEnabled] = settings.komgaCopyEnabled
                it[OfflineSettingsTable.keepNextSeries] =
                    settings.keepNextSeries.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
            }
        }
    }

    private fun ResultRow.toOfflineSettings(): OfflineSettings {
        return OfflineSettings(
            isOfflineModeEnabled = this[OfflineSettingsTable.isOfflineModeEnabled],
            userId = this[OfflineSettingsTable.userId]?.let { KomgaUserId(it) } ?: OfflineUser.ROOT,
            serverId = this[OfflineSettingsTable.serverId]?.let { OfflineMediaServerId(it) },
            downloadDirectory = PlatformFile(this[OfflineSettingsTable.downloadDirectory]),
            readProgressSyncDate = this[OfflineSettingsTable.readProgressSyncDate]
                ?.let { Instant.fromEpochSeconds(it) },
            dataSyncDate = this[OfflineSettingsTable.dataSyncDate]?.let { Instant.fromEpochSeconds(it) },
            preferLocalContent = this[OfflineSettingsTable.preferLocalContent],
            serverUnreachableTimeoutSeconds = this[OfflineSettingsTable.serverUnreachableTimeout],
            autoOfflineOnStartup = this[OfflineSettingsTable.autoOfflineOnStartup],
            checkOutdatedDownloads = this[OfflineSettingsTable.checkOutdatedDownloads],
            wifiOnlyDownloads = this[OfflineSettingsTable.wifiOnlyDownloads],
            moveDownloadsOnLocationChange = this[OfflineSettingsTable.moveDownloadsOnLocationChange],
            keepNextEnabled = this[OfflineSettingsTable.keepNextEnabled],
            komgaCopyEnabled = this[OfflineSettingsTable.komgaCopyEnabled],
            keepNextSeries = this[OfflineSettingsTable.keepNextSeries].split(",")
                .mapNotNull { entry ->
                    val parts = entry.split(":")
                    if (parts.size != 2 || parts[0].isBlank()) null
                    else parts[0] to (parts[1].toIntOrNull() ?: 2)
                }.toMap(),
        )
    }
}