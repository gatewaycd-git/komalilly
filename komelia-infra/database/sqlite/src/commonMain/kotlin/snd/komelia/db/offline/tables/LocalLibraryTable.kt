// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline.tables

import org.jetbrains.exposed.v1.core.Table

object LocalLibraryTable : Table("LOCAL_LIBRARY") {
    val libraryId = text("library_id")
    val folder = text("folder")
    val addedDate = long("added_date")
    val lastScanDate = long("last_scan_date").nullable()
    val status = text("status")
    val groupId = text("group_id").nullable()
    val rootFilesOnly = bool("root_files_only")
    val colour = long("colour").nullable()

    override val primaryKey = PrimaryKey(libraryId)
}

object LocalLibraryGroupTable : Table("LOCAL_LIBRARY_GROUP") {
    val id = text("id")
    val folder = text("folder")
    val addedDate = long("added_date")
    val lastScanDate = long("last_scan_date").nullable()
    val status = text("status")
    val name = text("name").nullable()
    val colour = long("colour").nullable()

    override val primaryKey = PrimaryKey(id)
}
