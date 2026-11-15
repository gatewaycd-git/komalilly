// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

/** A book cover made from its first page, small enough to keep in the database. */
class LocalCover(val bytes: ByteArray, val mediaType: String, val width: Int, val height: Int)

/** Turns a page image (any format the readers show) into a [LocalCover], or null when it can't. */
fun interface LocalCoverMaker {
    suspend fun make(pageImage: ByteArray): LocalCover?
}
