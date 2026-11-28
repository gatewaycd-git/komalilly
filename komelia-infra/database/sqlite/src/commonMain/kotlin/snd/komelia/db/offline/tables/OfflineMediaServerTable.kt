// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline.tables

import org.jetbrains.exposed.v1.core.Table

object OfflineMediaServerTable : Table("OFFLINE_MEDIA_SERVER") {
    val id = text("id")
    val url = text("url")
    val name = text("name").nullable()
    val colour = long("colour").nullable()
    val username = text("username").nullable()
    val signedIn = bool("signed_in").default(false)
    val lastUsedDate = long("last_used_date").nullable()
    val dataSyncDate = long("data_sync_date").nullable()
    val readProgressSyncDate = long("read_progress_sync_date").nullable()
    val plainHttpAllowed = bool("plain_http_allowed").nullable()

    override val primaryKey = PrimaryKey(id)
}