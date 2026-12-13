// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.komga.api.model

import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.MediaProfile

/** Its pages are pictures, for the comic reader; the others are for the EPUB reader. */
val KomeliaBook.isReadAsPictures: Boolean
    get() = canBeRead && (media.mediaProfile in PICTURE_PROFILES || media.epubDivinaCompatible)

private val PICTURE_PROFILES = setOf(MediaProfile.DIVINA, MediaProfile.PDF)

/** Whoever looked through its file, Komga or this app, could make something of it. */
val KomeliaBook.canBeRead: Boolean
    get() = media.status != KomgaMediaStatus.ERROR && media.status != KomgaMediaStatus.UNSUPPORTED &&
        (media.mediaProfile != null || media.epubDivinaCompatible)

/** What the app notes on a book of its own libraries that it can't read, where Komga has its ERR_1002 and so on. */
object LocalBookTrouble {
    const val NEEDS_PASSWORD = "LOCAL_NEEDS_PASSWORD"
    const val IS_A_PART = "LOCAL_IS_A_PART"
    const val NO_PAGES = "LOCAL_NO_PAGES"
}

enum class UnreadableReason {
    NEEDS_PASSWORD,
    IS_A_PART,
    NO_PAGES,
    KOMGA_NO_FILE,
    KOMGA_OTHER_KIND,
    KOMGA_PASSWORD,
    KOMGA_SOLID,
    KOMGA_NOT_YET,
    DAMAGED,
}

/** Why there is nothing to read in a book that isn't [canBeRead]. */
fun KomeliaBook.unreadableReason(): UnreadableReason = when (media.comment) {
    LocalBookTrouble.NEEDS_PASSWORD -> UnreadableReason.NEEDS_PASSWORD
    LocalBookTrouble.IS_A_PART, "ERR_1004" -> UnreadableReason.IS_A_PART
    LocalBookTrouble.NO_PAGES, "ERR_1006" -> UnreadableReason.NO_PAGES
    "ERR_1000" -> UnreadableReason.KOMGA_NO_FILE
    "ERR_1001" -> UnreadableReason.KOMGA_OTHER_KIND
    "ERR_1002" -> UnreadableReason.KOMGA_PASSWORD
    "ERR_1003" -> UnreadableReason.KOMGA_SOLID
    else -> when (media.status) {
        KomgaMediaStatus.UNSUPPORTED -> UnreadableReason.KOMGA_OTHER_KIND
        KomgaMediaStatus.UNKNOWN, KomgaMediaStatus.OUTDATED -> UnreadableReason.KOMGA_NOT_YET
        else -> UnreadableReason.DAMAGED
    }
}

/** For "Details": what is known of it, as it was noted. */
fun KomeliaBook.unreadableDetails(): String =
    listOf(media.status.name, media.comment, media.mediaType, url).filter { !it.isNullOrBlank() }.joinToString("\n")
