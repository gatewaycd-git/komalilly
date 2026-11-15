// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline.tables

import org.jetbrains.exposed.v1.core.Table

object OfflineSettingsTable : Table("SETTINGS") {
    val version = integer("version")
    val isOfflineModeEnabled = bool("is_offline_mode_enabled")
    val userId = text("user_id").nullable()
    val serverId = text("server_id").nullable()
    val downloadDirectory = text("download_directory")
    val readProgressSyncDate = long("read_progress_sync_date").nullable()
    val dataSyncDate = long("data_sync_date").nullable()
    val preferLocalContent = bool("prefer_local_content")
    val serverUnreachableTimeout = integer("server_unreachable_timeout")
    val autoOfflineOnStartup = bool("auto_offline_on_startup")
    val checkOutdatedDownloads = bool("check_outdated_downloads")
    val wifiOnlyDownloads = bool("wifi_only_downloads")
    val moveDownloadsOnLocationChange = bool("move_downloads_on_location_change")
    /** Comma-separated "seriesId:count" entries. */
    val keepNextSeries = text("keep_next_series")
    val keepNextEnabled = bool("keep_next_enabled")
    val komgaCopyEnabled = bool("komga_copy_enabled")

    override val primaryKey = PrimaryKey(version)
}