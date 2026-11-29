// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import snd.komelia.finder.FinderSource
import snd.komelia.finder.IssueDetails
import snd.komelia.finder.Person
import snd.komelia.finder.SourceIssue
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.PatchValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A book's comparison: what's offered and ticked, ComicVine's credits in Komga's words, and what Save sends. */
class BookChoiceTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun book(summary: String = "", summaryLock: Boolean = false) = json.decodeFromString<KomgaBookMetadata>(
        """{"title":"Volume 1: Los Angeles","titleLock":false,"summary":"$summary","summaryLock":$summaryLock,
        "number":"1","numberLock":false,"numberSort":1.0,"numberSortLock":false,"releaseDate":null,
        "releaseDateLock":false,"authors":[],"authorsLock":false,"tags":[],"tagsLock":false,"isbn":"",
        "isbnLock":false,"links":[],"linksLock":false,"created":"2026-11-27T08:00:00Z",
        "lastModified":"2026-11-27T08:00:00Z"}""",
    )

    private val details = IssueDetails(
        issue = SourceIssue(
            FinderSource.COMICVINE, "728398", "122978", "1", url = "https://comicvine.gamespot.com/x/4000-728398/",
        ),
        title = "Los Angeles",
        summary = "The first original comic set in this world.",
        releaseDate = "2019-11-20",
        people = listOf(Person("Andres Guinaldo", "artist, cover"), Person("Michael Green", "writer")),
        covers = listOf("https://cv/scale_large/main.jpg", "https://cv/scale_large/b.jpg"),
    )

    @Test
    fun `empty fields are ticked, the title and cover never, and the number is not offered`() {
        val c = BookChoice.compare(book(), details).associateBy { it.field }
        assertTrue(c.getValue(BookChoice.Field.SUMMARY).ticked)
        assertTrue(c.getValue(BookChoice.Field.RELEASE_DATE).ticked)
        assertTrue(c.getValue(BookChoice.Field.PEOPLE).ticked)
        assertTrue(c.getValue(BookChoice.Field.LINK).ticked)
        assertFalse(c.getValue(BookChoice.Field.TITLE).ticked)
        assertFalse(c.getValue(BookChoice.Field.COVER).ticked)
    }

    @Test
    fun `a summary the book has, or one locked, is not ticked`() {
        fun summaryOf(m: KomgaBookMetadata) =
            BookChoice.compare(m, details).first { it.field == BookChoice.Field.SUMMARY }
        assertFalse(summaryOf(book(summary = "Mine")).ticked)
        val locked = summaryOf(book(summaryLock = true))
        assertTrue(locked.locked)
        assertFalse(locked.ticked)
    }

    @Test
    fun `ComicVine's combined roles become one Komga author each, in Komga's words`() {
        assertEquals(
            listOf(
                KomgaAuthor("Andres Guinaldo", "penciller"),
                KomgaAuthor("Andres Guinaldo", "cover"),
                KomgaAuthor("Michael Green", "writer"),
            ),
            BookChoice.authorsOf(details.people),
        )
    }

    @Test
    fun `the request carries only the ticked fields, the link added with the source's name`() {
        val r = BookChoice.request(
            book(), details, setOf(BookChoice.Field.SUMMARY, BookChoice.Field.RELEASE_DATE, BookChoice.Field.LINK),
            "ComicVine",
        )
        assertEquals("The first original comic set in this world.", (r.summary as PatchValue.Some).value)
        assertEquals(LocalDate(2019, 11, 20), (r.releaseDate as PatchValue.Some).value)
        assertEquals("ComicVine", (r.links as PatchValue.Some).value.single().label)
        assertEquals(PatchValue.Unset, r.title)
        assertEquals(PatchValue.Unset, r.authors)
    }
}
