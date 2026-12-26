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

    /** No trouble yet: it is open, with a password that is forgotten when the app is closed. */
    const val OPEN_FOR_NOW = "LOCAL_OPEN_FOR_NOW"
    const val NO_PAGES = "LOCAL_NO_PAGES"
    const val OTHER_PACKING = "LOCAL_OTHER_PACKING"

    /** A CB7 packed so that unpacking it takes more memory than the app gets on this device. */
    const val NEEDS_MEMORY = "LOCAL_NEEDS_MEMORY"

    /** A PDF with a password, on an Android before 15, which can't open those. */
    const val PDF_PASSWORD = "LOCAL_PDF_PASSWORD"

    /** An EPUB from a shop, with DRM. */
    const val COPY_PROTECTED = "LOCAL_COPY_PROTECTED"

    /** fork (19 Dec): the system doesn't let the app read the file (its permissions); not damaged, read again later. */
    const val NO_LEAVE = "LOCAL_NO_LEAVE"
}

enum class UnreadableReason {
    NEEDS_PASSWORD,
    IS_A_PART,
    NO_PAGES,
    OTHER_PACKING,
    NEEDS_MEMORY,
    PDF_PASSWORD,
    COPY_PROTECTED,
    KOMGA_NO_FILE,
    KOMGA_OTHER_KIND,
    KOMGA_PASSWORD,
    KOMGA_SOLID,
    KOMGA_NOT_YET,
    NO_LEAVE,
    DAMAGED,
}

/** Why there is nothing to read in a book that isn't [canBeRead]. */
fun KomeliaBook.unreadableReason(): UnreadableReason = when (media.comment) {
    LocalBookTrouble.NEEDS_PASSWORD -> UnreadableReason.NEEDS_PASSWORD
    LocalBookTrouble.IS_A_PART, "ERR_1004" -> UnreadableReason.IS_A_PART
    LocalBookTrouble.NO_PAGES, "ERR_1006" -> UnreadableReason.NO_PAGES
    LocalBookTrouble.OTHER_PACKING -> UnreadableReason.OTHER_PACKING
    LocalBookTrouble.NEEDS_MEMORY -> UnreadableReason.NEEDS_MEMORY
    LocalBookTrouble.PDF_PASSWORD -> UnreadableReason.PDF_PASSWORD
    LocalBookTrouble.COPY_PROTECTED -> UnreadableReason.COPY_PROTECTED
    LocalBookTrouble.NO_LEAVE -> UnreadableReason.NO_LEAVE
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
