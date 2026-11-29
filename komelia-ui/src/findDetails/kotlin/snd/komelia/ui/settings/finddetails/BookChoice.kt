// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.datetime.LocalDate
import snd.komelia.finder.IssueDetails
import snd.komelia.finder.Person
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue

/**
 * One line of a book's comparison: what the book has now, what was found, and whether to take it. As for series,
 * only empty fields are ticked to start with, the title and the cover never (a book's cover is usually its first
 * page); a field locked in Komga is kept. The number, sort number and file name are never offered.
 */
data class BookChoice(
    val field: Field,
    val current: String,
    val found: String,
    val ticked: Boolean,
    val locked: Boolean,
) {
    enum class Field { SUMMARY, RELEASE_DATE, PEOPLE, LINK, TITLE, COVER }

    val same: Boolean get() = current == found

    companion object {
        /** The fields worth showing for [details]: those the source has a value for. */
        fun compare(m: KomgaBookMetadata, details: IssueDetails): List<BookChoice> {
            val list = mutableListOf<BookChoice>()
            fun add(field: Field, current: String, found: String?, locked: Boolean, tickEmpty: Boolean = true) {
                if (found.isNullOrBlank()) return
                list += BookChoice(field, current, found, ticked = tickEmpty && current.isBlank() && !locked, locked)
            }
            add(Field.SUMMARY, m.summary, details.summary, m.summaryLock)
            add(Field.RELEASE_DATE, m.releaseDate?.toString() ?: "", details.releaseDate, m.releaseDateLock)
            add(Field.PEOPLE, peopleText(m.authors), peopleText(authorsOf(details.people)), m.authorsLock)
            details.issue.url?.takeIf { url -> m.links.none { it.url == url } }?.let { url ->
                list += BookChoice(
                    Field.LINK, m.links.joinToString(", ") { it.label }, url, ticked = !m.linksLock, m.linksLock,
                )
            }
            add(Field.TITLE, m.title, details.title, m.titleLock, tickEmpty = false)
            details.covers.firstOrNull()?.let { list += BookChoice(Field.COVER, "", it, ticked = false, false) }
            return list
        }

        /**
         * The book with the locks Find details set itself taken off ([fields], by their names in the undo copy), so
         * a later save can replace those fields too (unticked to start, as they're no longer empty); locks the user
         * set stay. The same as for series.
         */
        fun withoutOwnLocks(m: KomgaBookMetadata, fields: Set<String>): KomgaBookMetadata = m.copy(
            titleLock = m.titleLock && "title" !in fields,
            summaryLock = m.summaryLock && "summary" !in fields,
            releaseDateLock = m.releaseDateLock && "releaseDate" !in fields,
            authorsLock = m.authorsLock && "authors" !in fields,
            linksLock = m.linksLock && "links" !in fields,
        )

        /**
         * The edit for the [ticked] fields; the link is added to what the book has (labelled with the source's
         * name). The cover isn't part of it (it's uploaded on its own).
         */
        fun request(
            m: KomgaBookMetadata,
            details: IssueDetails,
            ticked: Set<Field>,
            sourceName: String,
        ): KomgaBookMetadataUpdateRequest {
            fun <T> pick(field: Field, value: T?): PatchValue<T> =
                if (field in ticked && value != null) PatchValue.Some(value) else PatchValue.Unset
            return KomgaBookMetadataUpdateRequest(
                title = pick(Field.TITLE, details.title),
                summary = pick(Field.SUMMARY, details.summary),
                releaseDate = pick(Field.RELEASE_DATE, details.releaseDate?.let { dateOf(it) }),
                authors = pick(Field.PEOPLE, authorsOf(details.people).ifEmpty { null }),
                links = pick(Field.LINK, details.issue.url?.let { m.links + KomgaWebLink(sourceName, it) }),
            )
        }

        /**
         * The source's credits as Komga's authors: ComicVine writes several roles in one ("artist, cover"), Komga
         * wants one each, with its own words for them (an "artist" draws the pages: Komga's penciller).
         */
        fun authorsOf(people: List<Person>): List<KomgaAuthor> = people.flatMap { p ->
            val roles = p.role?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty()
            roles.ifEmpty { listOf("writer") }.map { KomgaAuthor(p.name, komgaRole(it)) }
        }.distinct()

        private fun komgaRole(role: String): String = when (role) {
            "artist", "penciler", "penciller", "pencils" -> "penciller"
            "inks" -> "inker"
            "colourist", "colors", "colours" -> "colorist"
            "letters" -> "letterer"
            "cover artist" -> "cover"
            else -> role
        }

        private fun peopleText(authors: List<KomgaAuthor>): String =
            authors.groupBy { it.name }.entries.joinToString(", ") { (name, a) ->
                "$name (${a.joinToString { it.role }})"
            }

        private fun dateOf(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()
    }
}
