// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.datetime.LocalDate
import snd.komga.client.common.KomgaAuthor

/**
 * The parts of a book's ComicInfo.xml (the common comic metadata file inside CBZs) a local library uses. Read with a
 * small tolerant reader: the format is flat elements under <ComicInfo>, and a broken file just gives fewer fields.
 */
data class ComicInfo(
    val title: String? = null,
    val number: String? = null,
    val summary: String? = null,
    val releaseDate: LocalDate? = null,
    val authors: List<KomgaAuthor> = emptyList(),
    val tags: List<String> = emptyList(),
    val isbn: String? = null,
) {
    companion object {
        private val roles = listOf(
            "Writer" to "writer",
            "Penciller" to "penciller",
            "Inker" to "inker",
            "Colorist" to "colorist",
            "Letterer" to "letterer",
            "CoverArtist" to "cover",
            "Editor" to "editor",
            "Translator" to "translator",
        )

        fun parse(xml: String): ComicInfo {
            fun field(name: String): String? = Regex("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name>")
                .find(xml)?.groupValues?.get(1)?.let(::decode)?.trim()?.ifBlank { null }

            fun list(name: String): List<String> =
                field(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

            val year = field("Year")?.toIntOrNull()
            val releaseDate = year?.takeIf { it in 1..9999 }?.let { y ->
                val month = field("Month")?.toIntOrNull()?.takeIf { it in 1..12 } ?: 1
                val day = field("Day")?.toIntOrNull()?.takeIf { it in 1..31 } ?: 1
                runCatching { LocalDate(y, month, day) }.getOrNull() ?: LocalDate(y, month, 1)
            }
            return ComicInfo(
                title = field("Title"),
                number = field("Number"),
                summary = field("Summary"),
                releaseDate = releaseDate,
                authors = roles.flatMap { (element, role) -> list(element).map { KomgaAuthor(it, role) } }
                    .distinct(),
                tags = (list("Tags") + list("Genre")).distinct(),
                isbn = field("GTIN"),
            )
        }

        private fun decode(text: String): String {
            val unwrapped = text.removePrefix("<![CDATA[").removeSuffix("]]>")
            return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);").replace(unwrapped) { m ->
                when (val e = m.groupValues[1]) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    else -> {
                        val code = if (e.startsWith("#x")) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
                        code?.takeIf { it in 1..0xFFFF }?.let { Char(it).toString() } ?: m.value
                    }
                }
            }
        }
    }
}
