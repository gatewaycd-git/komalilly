// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.opened

import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.local.LocalNames

/** How much of a file's beginning [incomingKind] looks at. */
const val KIND_BYTES = 1024

/**
 * What kind of book a file from another app is, or null when it is none. What is in it ([head]) counts first: a name
 * can be missing or cut short, and many apps call everything "application/octet-stream".
 */
fun incomingKind(name: String, mediaType: String?, head: ByteArray): LocalBookKind? {
    val typed = mediaType?.let { KINDS[it.substringBefore(';').trim().lowercase()] }
    // a photo called a PDF by the other app is still a photo
    val named = LocalNames.bookKind(name) ?: typed?.takeUnless { OTHER_ENDING.containsMatchIn(name) }
    // latin1, so that each byte is one letter
    val start = head.take(KIND_BYTES).joinToString("") { (it.toInt() and 0xFF).toChar().toString() }
    return when {
        // some have a line or two of something else before it
        "%PDF-" in start -> LocalBookKind.PDF
        start.startsWith("Rar!") -> LocalBookKind.RAR
        start.startsWith("7z\u00BC\u00AF\u0027\u001C") -> LocalBookKind.SEVEN_ZIP
        start.startsWith("ustar", TAR_MARK_AT) -> LocalBookKind.TAR
        start.startsWith("PK") -> {
            val isEpub = "application/epub+zip" in start || named == LocalBookKind.EPUB
            if (isEpub) LocalBookKind.EPUB else LocalBookKind.ZIP
        }

        // called a book, but packed in another way, damaged or empty: opening it says what is the matter
        else -> named
    }
}

private const val TAR_MARK_AT = 257
private val OTHER_ENDING = Regex("""\.[A-Za-z][A-Za-z0-9]{1,4}$""")

private val KINDS = mapOf(
    "application/pdf" to LocalBookKind.PDF,
    "application/epub+zip" to LocalBookKind.EPUB,
    "application/vnd.comicbook+zip" to LocalBookKind.ZIP,
    "application/x-cbz" to LocalBookKind.ZIP,
    "application/vnd.comicbook-rar" to LocalBookKind.RAR,
    "application/x-cbr" to LocalBookKind.RAR,
    "application/x-cb7" to LocalBookKind.SEVEN_ZIP,
    "application/x-cbt" to LocalBookKind.TAR,
)
