// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

/** Asked for a page, something answered that is no picture: a Wi-Fi's sign-in page, or one in front of the server. */
class NotAPictureException(message: String) : Exception(message)

/** How much of an answer is looked at for a web page's beginning. */
internal const val WEB_PAGE_START = 1024

/**
 * Whether [bytes] are a web page, or nothing. Only that: any other answer is left to the picture library, which knows
 * more kinds of pictures than could be listed here.
 */
internal fun isNoPicture(bytes: ByteArray): Boolean {
    if (bytes.isEmpty()) return true
    val start = bytes.decodeToString(0, minOf(bytes.size, WEB_PAGE_START)).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
    return start.startsWith('<') && WEB_PAGE.containsMatchIn(start)
}

private val WEB_PAGE = Regex("<(!doctype\\s+html|html|head|body)\\b", RegexOption.IGNORE_CASE)
