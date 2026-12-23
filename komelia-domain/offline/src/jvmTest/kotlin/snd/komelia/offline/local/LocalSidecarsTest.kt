// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.datetime.LocalDate
import snd.komelia.offline.book.model.OfflineBookMetadata
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.R2Location
import snd.komga.client.book.R2Locator
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LocalSidecarsTest {
    private val epoch = Instant.fromEpochSeconds(0)
    private val scanned = OfflineBookMetadata(
        bookId = KomgaBookId("b1"), title = "Bone 01", summary = "", number = "1", numberSort = 1f,
        releaseDate = null, authors = emptyList(), tags = emptyList(), isbn = "", links = emptyList(),
        titleLock = false, summaryLock = false, numberLock = false, numberSortLock = false,
        releaseDateLock = false, authorsLock = false, tagsLock = false, isbnLock = false, linksLock = false,
        created = epoch, lastModified = epoch,
    )

    @Test
    fun onlyEditedBookFieldsAreWrittenAndTheyComeBackLocked() {
        val edited = scanned.copy(
            title = "Out from Boneville", titleLock = true,
            releaseDate = LocalDate(1991, 7, 1), releaseDateLock = true,
            authors = listOf(KomgaAuthor("Jeff Smith", "writer")), authorsLock = true,
        )
        val text = LocalSidecars.toJson(BookSidecar(metadata = edited.toSidecar()))
        assertTrue("summary" !in text, "unedited fields aren't written")

        val parsed = LocalSidecars.parseBook(text)!!.metadata!!
        val restored = scanned.copy(summary = "from the file").withSidecar(parsed)
        assertEquals("Out from Boneville", restored.title)
        assertTrue(restored.titleLock)
        assertEquals(LocalDate(1991, 7, 1), restored.releaseDate)
        assertEquals(listOf(KomgaAuthor("Jeff Smith", "writer")), restored.authors)
        assertEquals("from the file", restored.summary, "fields that weren't edited keep following the book")
        assertEquals(false, restored.summaryLock)
    }

    @Test
    fun progressRoundTripsIncludingAnEpubPosition() {
        val progress = OfflineReadProgress(
            bookId = KomgaBookId("b1"), userId = LocalDevice.USER_ID, page = 12, completed = false,
            readDate = Instant.parse("2026-11-15T10:00:00Z"), lastModifiedDate = Instant.parse("2026-11-15T10:00:00Z"),
            createdDate = epoch,
            locator = R2Locator(href = "OEBPS/ch1.xhtml", type = "application/xhtml+xml",
                locations = R2Location(progression = 0.5f, position = 3)),
        )
        val text = LocalSidecars.toJson(BookSidecar(progress = progress.toSidecar()))
        val back = LocalSidecars.parseBook(text)!!.progress!!.toReadProgress(KomgaBookId("b1"), epoch)
        assertEquals(12, back.page)
        assertEquals(LocalDevice.USER_ID, back.userId)
        assertEquals(progress.lastModifiedDate, back.lastModifiedDate)
        assertEquals("OEBPS/ch1.xhtml", back.locator?.href)
        assertEquals(3, back.locator?.locations?.position)
    }

    @Test
    fun otherFilesAreNotMistakenForOurs() {
        assertNull(LocalSidecars.parseBook("""{"format":"something-else"}"""))
        assertNull(LocalSidecars.parseBook("not json"))
        assertNull(LocalSidecars.parseSeries("""{"metadata":{"name":"Bone"}}"""))
    }

    @Test
    fun mylarSeriesFillsUneditedFieldsOnly() {
        val mylar = LocalSidecars.parseMylar(
            """{"version":"1.0.2","metadata":{"type":"comicSeries","name":"Bone","publisher":"Cartoon Books",
               "description_text":"Three cousins.","status":"Ended","total_issues":55}}"""
        )!!
        val series = OfflineSeriesMetadata(
            seriesId = KomgaSeriesId("s1"), status = KomgaSeriesStatus.ONGOING, statusLock = false,
            title = "Bone (folder)", alternateTitles = emptyList(), alternateTitlesLock = false, titleLock = true,
            titleSort = "Bone", titleSortLock = false, summary = "", summaryLock = false, readingDirection = null,
            readingDirectionLock = false, publisher = "", publisherLock = false, ageRating = null,
            ageRatingLock = false, language = "", languageLock = false, genres = emptyList(), genresLock = false,
            tags = emptyList(), tagsLock = false, totalBookCount = null, totalBookCountLock = false,
            sharingLabels = emptyList(), sharingLabelsLock = false, links = emptyList(), linksLock = false,
        )
        val applied = series.withSidecar(mylar)
        assertEquals("Bone (folder)", applied.title, "the user's edited title wins over Mylar's")
        assertEquals("Cartoon Books", applied.publisher)
        assertEquals("Three cousins.", applied.summary)
        assertEquals(KomgaSeriesStatus.ENDED, applied.status)
        assertEquals(55, applied.totalBookCount)
        assertEquals(false, applied.publisherLock, "Mylar values aren't edits")

        val ours = series.copy(publisher = "Image", publisherLock = true).toSidecar()
        assertEquals(listOf("title", "publisher"), ours.locked)
        assertEquals("Image", series.withSidecar(ours).publisher)
    }

    private val edited = SeriesSidecarMetadata(summary = "Three cousins.", locked = listOf("summary"))

    @Test
    fun mylarsFileIsMergedAlsoWithAMarkAtItsStart() {
        val plain = """{"version":"1.0.2","metadata":{"name":"Bone","comicid":12345}}"""
        val merged = checkNotNull(LocalSidecars.mergeMylar("\uFEFF$plain", edited))
        assertEquals(merged, LocalSidecars.mergeMylar(plain, edited))
        assertTrue("12345" in merged && "1.0.2" in merged && "Three cousins." in merged, merged)
        assertEquals("Bone", LocalSidecars.parseMylar("\uFEFF$plain")?.title)
        assertTrue("comicSeries" in checkNotNull(LocalSidecars.mergeMylar(null, edited)))
        // an empty file holds nothing that could be lost
        assertTrue("comicSeries" in checkNotNull(LocalSidecars.mergeMylar(" \n", edited)))
    }

    /** It was replaced by a new one, and all else in it lost (23 Dec). */
    @Test
    fun aMylarFileThatCantBeReadIsLeftAlone() {
        val unreadable = listOf(
            """{"metadata":{"name":"Bone","comicid":12345},}""",
            """{"metadata":{"name":"Bone"""",
            """[{"metadata":{"name":"Bone"}}]""",
            """{"metadata":"Bone"}""",
            "not JSON at all",
        )
        for (text in unreadable) assertNull(LocalSidecars.mergeMylar(text, edited), text)
    }
}
