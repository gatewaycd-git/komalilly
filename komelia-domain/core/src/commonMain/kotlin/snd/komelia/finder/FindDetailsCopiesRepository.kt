// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

/**
 * Where Find details keeps its copies for Komga series (undo, and "before Find details" for restore), as JSON, per
 * server and series. Local libraries keep theirs next to the books instead.
 */
interface FindDetailsCopiesRepository {
    suspend fun get(server: String, seriesId: String, kind: String): String?
    suspend fun put(server: String, seriesId: String, kind: String, copy: String)
    suspend fun delete(server: String, seriesId: String, kind: String)
}
