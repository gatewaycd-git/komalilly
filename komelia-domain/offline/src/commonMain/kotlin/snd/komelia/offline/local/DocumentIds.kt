// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

private const val DOCUMENTS_SHORTCUT = "home:"
private const val DOCUMENTS_FOLDER = "primary:Documents"

/**
 * Android's folder picker has two ids for one folder: the Documents shortcut in its side menu gives "home:Comics",
 * the way through the device's storage "primary:Documents/Comics". This is always the second, so that two libraries
 * (or a library and the downloads) in the same folder are seen to overlap, however each was picked.
 */
internal fun plainDocumentId(id: String): String {
    if (!id.startsWith(DOCUMENTS_SHORTCUT)) return id
    val inside = id.removePrefix(DOCUMENTS_SHORTCUT)
    return if (inside.isEmpty()) DOCUMENTS_FOLDER else "$DOCUMENTS_FOLDER/$inside"
}
