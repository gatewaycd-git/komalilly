// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.offline.mediacontainer.RAR_MEDIA_TYPE

/** What a file in a series folder is, judged by its extension. */
enum class LocalBookKind(val mediaType: String) {
    ZIP("application/zip"),
    RAR(RAR_MEDIA_TYPE),
    SEVEN_ZIP("application/x-7z-compressed"),
    TAR("application/x-tar"),
    PDF("application/pdf"),
    EPUB("application/epub+zip"),

    /** A folder of images inside a series folder (Series/Book/001.jpg …); its pages are read straight from it. */
    IMAGE_FOLDER(LocalFolderPages.MEDIA_TYPE),
}

/** Naming rules for local libraries: names come from folders and files, nothing is guessed beyond that. */
object LocalNames {
    // the " [id]" Komalilly adds to download folders: letters and digits mixed, so "[2012]" and "[Digital]" stay
    private val downloadIdSuffix = Regex("""\s\[(?=[A-Za-z0-9-]*[A-Za-z])(?=[A-Za-z0-9-]*[0-9])[A-Za-z0-9-]{3,40}]$""")

    private val imageTypes = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "avif" to "image/avif",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "jxl" to "image/jxl",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
    )

    /** Hidden entries (".komalilly", ".DS_Store") and macOS resource forks are never books, series or pages. */
    fun isHidden(name: String): Boolean = name.startsWith(".") || name == "__MACOSX"

    fun seriesName(folderName: String): String = folderName.replace(downloadIdSuffix, "").ifBlank { folderName }

    /** A book's starting title: its file name without the extension (and without a download " [id]"). */
    fun bookTitle(fileName: String): String = seriesName(fileName.substringBeforeLast('.', fileName))

    fun bookKind(fileName: String): LocalBookKind? = when (extension(fileName)) {
        "cbz", "zip" -> LocalBookKind.ZIP
        "cbr", "rar" -> LocalBookKind.RAR
        "cb7", "7z" -> LocalBookKind.SEVEN_ZIP
        "cbt", "tar" -> LocalBookKind.TAR
        "pdf" -> LocalBookKind.PDF
        "epub" -> LocalBookKind.EPUB
        else -> null
    }

    /** What the name of a book's file can end in. */
    val bookEndings = setOf("cbz", "zip", "cbr", "rar", "cb7", "7z", "cbt", "tar", "pdf", "epub")

    /** The media type of a page image, or null when the file isn't an image a reader can show. */
    fun imageMediaType(fileName: String): String? = imageTypes[extension(fileName)]

    private fun extension(fileName: String) = fileName.substringAfterLast('.', "").lowercase()
}

/**
 * Orders names the way people expect: case-insensitive, with runs of digits compared as numbers, so "2.jpg" comes
 * before "10.jpg" and "Vol 9" before "Vol 10".
 */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        var result = 0
        while (result == 0 && i < a.length && j < b.length) {
            if (a[i].isDigit() && b[j].isDigit()) {
                val endA = digitsEnd(a, i)
                val endB = digitsEnd(b, j)
                result = compareNumbers(a.substring(i, endA), b.substring(j, endB))
                i = endA
                j = endB
            } else {
                result = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                i++
                j++
            }
        }
        if (result == 0) result = (a.length - i).compareTo(b.length - j)
        return if (result != 0) result else a.compareTo(b)
    }

    private fun digitsEnd(s: String, start: Int): Int {
        var end = start
        while (end < s.length && s[end].isDigit()) end++
        return end
    }

    private fun compareNumbers(x: String, y: String): Int {
        val a = x.trimStart('0')
        val b = y.trimStart('0')
        if (a.length != b.length) return a.length.compareTo(b.length)
        val byDigits = a.compareTo(b)
        return if (byDigits != 0) byDigits else x.length.compareTo(y.length)
    }
}
