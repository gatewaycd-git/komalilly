// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.tables

import org.jetbrains.exposed.v1.core.Table

/** Find details' copies for Komga series (V46). */
object FindDetailsCopiesTable : Table("FindDetailsCopies") {
    val server = text("server")
    val seriesId = text("series_id")
    val kind = text("kind")
    val copy = text("copy")

    override val primaryKey = PrimaryKey(server, seriesId, kind)
}
