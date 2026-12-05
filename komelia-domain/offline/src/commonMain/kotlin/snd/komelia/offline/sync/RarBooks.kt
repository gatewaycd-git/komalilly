// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

/**
 * CBR (RAR) books: Komga streams them (it unpacks the pages itself), but the app has nothing to read a RAR file with,
 * so a downloaded one could never be opened. Planned as its own version (1.4.0, with libarchive); until then they are
 * refused before anything is fetched. Komga calls them "application/x-rar-compressed", with "; version=4" or "5" for
 * newer scans; "application/vnd.rar" is the registered name, in case a server uses it.
 */
fun isRarBook(mediaType: String?): Boolean {
    val type = mediaType?.trim()?.lowercase() ?: return false
    return type.startsWith("application/x-rar") || type.startsWith("application/vnd.rar")
}

/** A download refused because the book is a CBR (RAR); its message is what the user reads, everywhere it's shown. */
class RarDownloadRefusedException : Exception(
    "CBR (RAR) books can't be downloaded yet. Read them streamed; downloading them is planned for a future version."
)

/** A CBR downloaded by an earlier build: there's nothing to read it with on the device. */
class RarNotReadableException : Exception(
    "This CBR (RAR) book can't be read from the device yet. Read it streamed while the server answers; reading " +
        "downloaded CBR books is planned for a future version."
)
