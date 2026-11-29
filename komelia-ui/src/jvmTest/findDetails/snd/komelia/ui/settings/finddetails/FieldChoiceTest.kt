// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.serialization.json.Json
import snd.komelia.finder.DetailsStatus
import snd.komelia.finder.FinderSource
import snd.komelia.finder.SeriesDetails
import snd.komelia.finder.SourceSeries
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaSeries
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The comparison: what's offered, what's ticked, what's kept, and what Save would send. */
class FieldChoiceTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun series(publisher: String = "", publisherLock: Boolean = false, genresLock: Boolean = false) =
        KomeliaSeries(
            json.decodeFromString<KomgaSeries>(SERIES).let { s ->
                s.copy(metadata = s.metadata.copy(publisher = publisher, publisherLock = publisherLock,
                    genres = listOf("Humor"), genresLock = genresLock))
            },
            null,
        )

    private val details = SeriesDetails(
        series = SourceSeries(FinderSource.ANILIST, "30002", "Bone", url = "https://anilist.co/manga/30002"),
        title = "Bone",
        summary = "Three cousins.",
        status = DetailsStatus.ENDED,
        publisher = "Cartoon Books",
        genres = listOf("Fantasy", "Humor"),
        alternativeTitles = listOf("ボーン"),
    )

    private fun field(list: List<FieldChoice>, f: FieldChoice.Field) = list.single { it.field == f }

    @Test
    fun `empty fields are ticked, filled ones offered unticked, the same ones say so`() {
        val list = FieldChoice.compare(series(publisher = "Cartoon Books"), details)
        assertTrue(field(list, FieldChoice.Field.SUMMARY).ticked)
        assertTrue(field(list, FieldChoice.Field.PUBLISHER).same)
        assertFalse(field(list, FieldChoice.Field.GENRES).ticked, "the series has genres: not replaced unasked")
        assertTrue(field(list, FieldChoice.Field.LINK).ticked, "a link back is always added")
    }

    @Test
    fun `an issue count isn't offered as the total of collected volumes`() {
        val issues = details.copy(
            series = SourceSeries(FinderSource.COMICVINE, "1", "Lantern Harbor", url = "https://comicvine.example/1"),
            totalCount = 12,
        )
        val collected = FieldChoice.compare(series(), issues, collectedBooks = true)
        assertTrue(collected.none { it.field == FieldChoice.Field.TOTAL_BOOK_COUNT }, "12 issues aren't 12 volumes")

        val single = FieldChoice.compare(series(), issues, collectedBooks = false)
        assertTrue(field(single, FieldChoice.Field.TOTAL_BOOK_COUNT).ticked, "single issues: the count is theirs")

        val volumes = details.copy(totalCount = 9)
        val manga = FieldChoice.compare(series(), volumes, collectedBooks = true)
        assertTrue(field(manga, FieldChoice.Field.TOTAL_BOOK_COUNT).ticked, "AniList counts volumes: kept")
    }

    @Test
    fun `your locks are kept, Find details' own can be replaced`() {
        val locked = FieldChoice.compare(series(publisher = "Mine", publisherLock = true), details)
        assertTrue(field(locked, FieldChoice.Field.PUBLISHER).locked)
        assertFalse(field(locked, FieldChoice.Field.PUBLISHER).ticked)

        val own = FieldChoice.withoutOwnLocks(series(publisher = "Old", publisherLock = true), setOf("publisher"))
        val again = FieldChoice.compare(own, details)
        assertFalse(field(again, FieldChoice.Field.PUBLISHER).locked)
        assertFalse(field(again, FieldChoice.Field.PUBLISHER).ticked, "offered, unticked to start")
    }

    @Test
    fun `Save sends only the ticked fields, adding to titles and links`() {
        val s = series()
        val r = FieldChoice.request(s, details, setOf(FieldChoice.Field.SUMMARY, FieldChoice.Field.LINK,
            FieldChoice.Field.ALTERNATIVE_TITLES, FieldChoice.Field.STATUS))
        assertEquals("Three cousins.", (r.summary as PatchValue.Some).value)
        assertEquals(KomgaSeriesStatus.ENDED, (r.status as PatchValue.Some).value)
        assertIs<PatchValue.Unset>(r.publisher)
        assertIs<PatchValue.Unset>(r.genres)
        val links = (r.links as PatchValue.Some).value
        assertEquals("AniList" to "https://anilist.co/manga/30002", links.last().label to links.last().url)
        assertEquals(listOf("ボーン"), (r.alternateTitles as PatchValue.Some).value.map { it.title })
    }

    @Test
    fun `the preview behind the sheet shows the ticked values and nothing else`() {
        val m = FieldChoice.preview(series(), details, setOf(FieldChoice.Field.SUMMARY))
        assertEquals("Three cousins.", m.summary)
        assertEquals("", m.publisher)
        assertEquals(listOf("Humor"), m.genres)
    }

    private companion object {
        const val DATE = "2026-01-01T00:00:00Z"
        const val SERIES = """
            {"id":"s1","libraryId":"l1","name":"Bone","url":"/comics/Bone","created":"$DATE","lastModified":"$DATE",
            "fileLastModified":"$DATE","booksCount":2,"booksReadCount":0,"booksUnreadCount":2,"booksInProgressCount":0,
            "metadata":{"status":"ONGOING","statusLock":false,"title":"Bone","titleLock":false,
            "titleSort":"Bone","titleSortLock":false,"summary":"","summaryLock":false,
            "readingDirection":"LEFT_TO_RIGHT","readingDirectionLock":false,"publisher":"","publisherLock":false,
            "ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],
            "genresLock":false,"tags":[],"tagsLock":false,"totalBookCount":null,"totalBookCountLock":false,
            "sharingLabels":[],"sharingLabelsLock":false,"links":[],"linksLock":false,"alternateTitles":[],
            "alternateTitlesLock":false,"created":"$DATE","lastModified":"$DATE"},
            "booksMetadata":{"authors":[],"tags":[],"releaseDate":null,"summary":"","summaryNumber":"",
            "created":"$DATE","lastModified":"$DATE"},
            "deleted":false,"oneshot":false}
        """
    }
}
