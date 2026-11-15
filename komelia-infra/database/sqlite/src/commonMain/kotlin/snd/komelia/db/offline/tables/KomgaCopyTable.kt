// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline.tables

import org.jetbrains.exposed.v1.core.Table

object KomgaCopyTable : Table("KOMGA_COPY") {
    val serverId = text("server_id")
    val fullSyncDate = long("full_sync_date").nullable()
    val catchUpDate = long("catch_up_date").nullable()
    val existenceCheckDate = long("existence_check_date").nullable()

    override val primaryKey = PrimaryKey(serverId)
}
