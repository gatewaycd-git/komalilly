// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import snd.komelia.komga.api.KomgaApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.book.KomgaReadStatus
import snd.komga.client.book.MediaProfile
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.common.PatchValue
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.search.BookConditionBuilder
import snd.komga.client.search.KomgaSearchCondition
import snd.komga.client.search.SeriesConditionBuilder
import snd.komga.client.search.allOfBooks
import snd.komga.client.search.allOfSeries
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus
import java.awt.image.BufferedImage
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/** What is asked for, the filter as the screens build it, and whether a series or book is what is meant. */
internal typealias SeriesQuestion = Triple<String, SeriesConditionBuilder.() -> Unit, (KomeliaSeries) -> Boolean>
internal typealias BookQuestion = Triple<String, BookConditionBuilder.() -> Unit, (KomeliaBook) -> Boolean>

/**
 * Two libraries with details of all kinds, and every question the screens can ask about them: put to the device's own
 * data ([OfflineSearchTest]) and to a real Komga ([SameAnswersLiveTest]). [api] is who is asked; the libraries are
 * [comics] and [shorts] there.
 */
internal class SearchQuestions(
    private val api: KomgaApi,
    val comics: KomgaLibraryId,
    val shorts: KomgaLibraryId,
) {
    private val all = KomgaPageRequest(unpaged = true)
    private val both: SeriesConditionBuilder.() -> Unit =
        { anyOf { library { isEqualTo(comics) }; library { isEqualTo(shorts) } } }
    private val inBoth: BookConditionBuilder.() -> Unit =
        { anyOf { library { isEqualTo(comics) }; library { isEqualTo(shorts) } } }

    suspend fun series(
        question: SeriesConditionBuilder.() -> Unit = {},
        text: String? = null,
        page: KomgaPageRequest = all,
    ) = api.seriesApi.getSeriesList(allOfSeries { both(); question() }, text, page)

    suspend fun books(
        question: BookConditionBuilder.() -> Unit = {},
        text: String? = null,
        page: KomgaPageRequest = all,
    ) = api.bookApi.getBookList(allOfBooks { inBoth(); question() }, text, page)

    suspend fun series(name: String) = series().content.single { it.name == name }
    suspend fun book(name: String) = books().content.single { it.name == name }

    /**
     * Names in capitals, others in small letters or with accents, and some with nothing filled in. The books are read
     * [apart] from each other: Komga says when to the second.
     */
    suspend fun fillInTheDetails(apart: Duration = Duration.ZERO) {
        api.seriesApi.update(
            series("Bone").id,
            KomgaSeriesMetadataUpdateRequest(
                status = PatchValue.Some(KomgaSeriesStatus.ENDED),
                publisher = PatchValue.Some("Cartoon Books"),
                language = PatchValue.Some("en"),
                ageRating = PatchValue.Some(12),
                genres = PatchValue.Some(listOf("Fantasy", "Humor")),
                tags = PatchValue.Some(listOf("Dragons", "Black and White")),
                totalBookCount = PatchValue.Some(3),
                sharingLabels = PatchValue.Some(listOf("Kids")),
            )
        )
        api.seriesApi.update(
            series("akira").id,
            KomgaSeriesMetadataUpdateRequest(
                status = PatchValue.Some(KomgaSeriesStatus.HIATUS),
                publisher = PatchValue.Some("Kodansha"),
                language = PatchValue.Some("ja"),
                ageRating = PatchValue.Some(18),
                genres = PatchValue.Some(listOf("Science Fiction")),
                tags = PatchValue.Some(listOf("Black and White")),
                totalBookCount = PatchValue.Some(6),
            )
        )
        api.seriesApi.update(
            series("Zot").id,
            KomgaSeriesMetadataUpdateRequest(
                status = PatchValue.Some(KomgaSeriesStatus.ABANDONED),
                publisher = PatchValue.Some("Eclipse"),
                language = PatchValue.Some("en"),
                genres = PatchValue.Some(listOf("humor")),
                sharingLabels = PatchValue.Some(listOf("Friends")),
            )
        )
        suspend fun details(name: String, date: LocalDate?, authors: List<KomgaAuthor>, tags: List<String>) =
            api.bookApi.updateMetadata(
                book(name).id,
                KomgaBookMetadataUpdateRequest(
                    releaseDate = date?.let { PatchValue.Some(it) } ?: PatchValue.Unset,
                    authors = PatchValue.Some(authors),
                    tags = PatchValue.Some(tags),
                )
            )
        details("Bone 01", LocalDate(1991, 7, 1), listOf(KomgaAuthor("Jeff Smith", "writer")), listOf("First Issue"))
        details("Bone 02", LocalDate(1991, 9, 1), listOf(KomgaAuthor("Jeff Smith", "writer")), emptyList())
        details("Bone 03", null, listOf(KomgaAuthor("Steve Hamaker", "colorist")), emptyList())
        val otomo = KomgaAuthor("Katsuhiro Otomo", "writer")
        val mcCloud = KomgaAuthor("Scott McCloud", "penciller")
        details("akira 1", LocalDate(1982, 12, 6), listOf(otomo), listOf("Neo-Tokyo"))
        details("Zot 1", LocalDate(1984, 4, 1), listOf(mcCloud), listOf("First Issue"))

        api.bookApi.markReadProgress(book("Bone 01").id, KomgaBookReadProgressUpdateRequest(completed = true))
        delay(apart)
        api.bookApi.markReadProgress(book("Bone 02").id, KomgaBookReadProgressUpdateRequest(page = 1))
        delay(apart)
        api.bookApi.markReadProgress(book("Zot 1").id, KomgaBookReadProgressUpdateRequest(completed = true))
    }

    private infix fun String.same(other: String) = equals(other, ignoreCase = true)
    private val before1990 = LocalDate(1990, 1, 1)
    private fun day(date: LocalDate) = date.atStartOfDayIn(TimeZone.UTC)
    private fun KomeliaSeries.tags() = metadata.tags + booksMetadata.tags

    @Suppress("LongMethod")    // one long list
    fun aboutSeries(): List<SeriesQuestion> = listOf(
            Triple("library", { library { isEqualTo(shorts) } }, { it.libraryId == shorts }),
            Triple("not that library", { library { isNotEqualTo(shorts) } }, { it.libraryId == comics }),
            Triple("genre", { genre { isEqualTo("Fantasy") } }, { s -> s.metadata.genres.any { it same "Fantasy" } }),
            Triple("genre, whatever its capitals", { genre { isEqualTo("HUMOR") } },
                { s -> s.metadata.genres.any { it same "humor" } }),
            Triple("not that genre", { genre { isNotEqualTo("Humor") } },
                { s -> s.metadata.genres.none { it same "humor" } }),
            Triple("no genre", { genre { isNull() } }, { it.metadata.genres.isEmpty() }),
            Triple("tag of the series", { tag { isEqualTo("Black and White") } },
                { s -> s.tags().any { it same "black and white" } }),
            Triple("tag of a book in it", { tag { isEqualTo("First Issue") } },
                { s -> s.tags().any { it same "first issue" } }),
            Triple("not that tag", { tag { isNotEqualTo("First Issue") } },
                { s -> s.tags().none { it same "first issue" } }),
            Triple("no tag", { tag { isNull() } }, { it.tags().isEmpty() }),
            Triple("author", { author { isEqualTo(KomgaSearchCondition.AuthorMatch("Jeff Smith", null)) } },
                { s -> s.booksMetadata.authors.any { it.name same "Jeff Smith" } }),
            Triple("author by role", { author { isEqualTo(KomgaSearchCondition.AuthorMatch(null, "colorist")) } },
                { s -> s.booksMetadata.authors.any { it.role == "colorist" } }),
            Triple("author in another role",
                { author { isEqualTo(KomgaSearchCondition.AuthorMatch("Jeff Smith", "colorist")) } }, { false }),
            Triple("not that author", { author { isNotEqualTo(KomgaSearchCondition.AuthorMatch("Jeff Smith", null)) } },
                { s -> s.booksMetadata.authors.none { it.name same "Jeff Smith" } }),
            Triple("sharing label", { sharingLabel { isEqualTo("Kids") } },
                { s -> s.metadata.sharingLabels.any { it same "kids" } }),
            Triple("not that sharing label", { sharingLabel { isNotEqualTo("Kids") } },
                { s -> s.metadata.sharingLabels.none { it same "kids" } }),
            Triple("no sharing label", { sharingLabel { isNull() } }, { it.metadata.sharingLabels.isEmpty() }),
            Triple("publisher", { publisher { isEqualTo("Cartoon Books") } },
                { it.metadata.publisher same "Cartoon Books" }),
            Triple("not that publisher", { publisher { isNotEqualTo("Cartoon Books") } },
                { !(it.metadata.publisher same "Cartoon Books") }),
            Triple("language", { language { isEqualTo("ja") } }, { it.metadata.language == "ja" }),
            Triple("not that language", { language { isNotEqualTo("en") } }, { it.metadata.language != "en" }),
            Triple("status", { seriesStatus { isEqualTo(KomgaSeriesStatus.ENDED) } },
                { it.metadata.status == KomgaSeriesStatus.ENDED }),
            Triple("not that status", { seriesStatus { isNotEqualTo(KomgaSeriesStatus.ENDED) } },
                { it.metadata.status != KomgaSeriesStatus.ENDED }),
            Triple("age rating", { ageRating { isEqualTo(12) } }, { it.metadata.ageRating == 12 }),
            Triple("not that age rating", { ageRating { isNotEqualTo(12) } }, { it.metadata.ageRating != 12 }),
            Triple("this age or older", { ageRating { greaterThan(12) } }, { (it.metadata.ageRating ?: 0) >= 12 }),
            Triple("this age or younger", { ageRating { lessThan(18) } }, { (it.metadata.ageRating ?: 99) <= 18 }),
            Triple("no age rating", { ageRating { isNull() } }, { it.metadata.ageRating == null }),
            Triple("any age rating", { ageRating { isNotNull() } }, { it.metadata.ageRating != null }),
            Triple("complete", { isCompleted() }, { it.metadata.totalBookCount == it.booksCount }),
            Triple("not complete", { isNotCompleted() },
                { s -> s.metadata.totalBookCount?.let { it != s.booksCount } == true }),
            Triple("one-shot", { isOneshot() }, { it.oneshot }),
            Triple("not a one-shot", { isNotOneshot() }, { !it.oneshot }),
            Triple("deleted", { isDeleted() }, { it.deleted }),
            Triple("not deleted", { isNotDeleted() }, { !it.deleted }),
            Triple("read", { readStatus { isEqualTo(KomgaReadStatus.READ) } }, { it.booksReadCount == it.booksCount }),
            Triple("unread", { readStatus { isEqualTo(KomgaReadStatus.UNREAD) } },
                { it.booksReadCount + it.booksInProgressCount == 0 }),
            Triple("in progress", { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } },
                { it.booksReadCount + it.booksInProgressCount > 0 && it.booksReadCount < it.booksCount }),
            Triple("not read", { readStatus { isNotEqualTo(KomgaReadStatus.READ) } },
                { it.booksReadCount < it.booksCount }),
            Triple("not unread", { readStatus { isNotEqualTo(KomgaReadStatus.UNREAD) } },
                { it.booksReadCount + it.booksInProgressCount > 0 }),
            Triple("title is", { title { isEqualTo("Bone") } }, { it.metadata.title same "Bone" }),
            Triple("title isn't", { title { isNotEqualTo("Bone") } }, { !(it.metadata.title same "Bone") }),
            Triple("title has", { title { contains("ON") } }, { "on" in it.metadata.title.lowercase() }),
            Triple("title hasn't", { title { doeNotContain("ON") } }, { "on" !in it.metadata.title.lowercase() }),
            Triple("title with a percent sign", { title { contains("0%") } }, { "0%" in it.metadata.title }),
            Triple("title begins", { title { beginsWith("Bo") } }, { it.metadata.title.lowercase().startsWith("bo") }),
            Triple("title doesn't begin", { title { doesNotBeginWith("Bo") } },
                { !it.metadata.title.lowercase().startsWith("bo") }),
            Triple("title ends", { title { endsWith("KNOWN") } },
                { it.metadata.title.lowercase().endsWith("known") }),
            Triple("title doesn't end", { title { doesNotEndWith("known") } },
                { !it.metadata.title.lowercase().endsWith("known") }),
            Triple("sorted title begins", { titleSort { beginsWith("A") } },
                { it.metadata.titleSort.lowercase().startsWith("a") }),
            Triple("title begins with an accent", { title { beginsWith("Él") } }, { it.metadata.title == "Élan" }),
            Triple("title begins, its accent left out", { title { beginsWith("el") } },
                { it.metadata.title == "Élan" }),
            Triple("title has, its accent in capitals", { title { contains("ÉLA") } }, { it.metadata.title == "Élan" }),
            Triple("sorted title begins, its accent left out", { titleSort { beginsWith("e") } },
                { it.metadata.title == "Élan" }),
            Triple("released after", { releaseDate { isAfter(day(before1990)) } },
                { s -> s.booksMetadata.releaseDate?.let { it > before1990 } == true }),
            Triple("released before", { releaseDate { isBefore(day(before1990)) } },
                { s -> s.booksMetadata.releaseDate?.let { it < before1990 } == true }),
            Triple("released lately", { releaseDate { isInLast(30.days) } }, { false }),
            Triple("any of two", { anyOf { genre { isEqualTo("Fantasy") }; language { isEqualTo("ja") } } },
                { s -> s.metadata.genres.any { it same "fantasy" } || s.metadata.language == "ja" }),
            Triple("both", { genre { isEqualTo("Humor") }; library { isEqualTo(shorts) } },
                { s -> s.metadata.genres.any { it same "humor" } && s.libraryId == shorts }),
        )

    suspend fun aboutBooks(): List<BookQuestion> {
        val bone = series("Bone").id
        return listOf(
            Triple("library", { library { isEqualTo(comics) } }, { it.libraryId == comics }),
            Triple("not that library", { library { isNotEqualTo(comics) } }, { it.libraryId == shorts }),
            Triple("series", { seriesId { isEqualTo(bone) } }, { it.seriesId == bone }),
            Triple("not that series", { seriesId { isNotEqualTo(bone) } }, { it.seriesId != bone }),
            Triple("tag", { tag { isEqualTo("First Issue") } }, { b -> b.metadata.tags.any { it same "first issue" } }),
            Triple("not that tag", { tag { isNotEqualTo("First Issue") } },
                { b -> b.metadata.tags.none { it same "first issue" } }),
            Triple("no tag", { tag { isNull() } }, { it.metadata.tags.isEmpty() }),
            Triple("author", { author { isEqualTo(KomgaSearchCondition.AuthorMatch("Jeff Smith", null)) } },
                { b -> b.metadata.authors.any { it.name same "Jeff Smith" } }),
            Triple("author and role",
                { author { isEqualTo(KomgaSearchCondition.AuthorMatch("Steve Hamaker", "Colorist")) } },
                { b -> b.metadata.authors.any { it.name == "Steve Hamaker" } }),
            Triple("not that author", { author { isNotEqualTo(KomgaSearchCondition.AuthorMatch("Jeff Smith", null)) } },
                { b -> b.metadata.authors.none { it.name same "Jeff Smith" } }),
            Triple("read", { readStatus { isEqualTo(KomgaReadStatus.READ) } }, { it.readProgress?.completed == true }),
            Triple("unread", { readStatus { isEqualTo(KomgaReadStatus.UNREAD) } }, { it.readProgress == null }),
            Triple("in progress", { readStatus { isEqualTo(KomgaReadStatus.IN_PROGRESS) } },
                { it.readProgress?.completed == false }),
            Triple("not read", { readStatus { isNotEqualTo(KomgaReadStatus.READ) } },
                { it.readProgress?.completed != true }),
            Triple("not unread", { readStatus { isNotEqualTo(KomgaReadStatus.UNREAD) } }, { it.readProgress != null }),
            Triple("not in progress", { readStatus { isNotEqualTo(KomgaReadStatus.IN_PROGRESS) } },
                { it.readProgress?.completed != false }),
            Triple("title is", { title { isEqualTo("Bone 01") } }, { it.metadata.title same "Bone 01" }),
            Triple("title has", { title { contains("KI") } }, { "ki" in it.metadata.title.lowercase() }),
            Triple("this number or after", { numberSort { greaterThan(2f) } }, { it.metadata.numberSort >= 2f }),
            Triple("this number or before", { numberSort { lessThan(2f) } }, { it.metadata.numberSort <= 2f }),
            Triple("number", { numberSort { isEqualTo(3f) } }, { it.metadata.numberSort == 3f }),
            Triple("not that number", { numberSort { isNotEqualTo(3f) } }, { it.metadata.numberSort != 3f }),
            Triple("ready", { mediaStatus { isEqualTo(KomgaMediaStatus.READY) } },
                { it.media.status == KomgaMediaStatus.READY }),
            Triple("not ready", { mediaStatus { isNotEqualTo(KomgaMediaStatus.READY) } },
                { it.media.status != KomgaMediaStatus.READY }),
            Triple("comics", { mediaProfile { isEqualTo(MediaProfile.DIVINA) } },
                { it.media.mediaProfile == MediaProfile.DIVINA }),
            Triple("not comics", { mediaProfile { isNotEqualTo(MediaProfile.DIVINA) } },
                { it.media.mediaProfile != MediaProfile.DIVINA }),
            Triple("released after", { releaseDate { isAfter(day(before1990)) } },
                { b -> b.metadata.releaseDate?.let { it > before1990 } == true }),
            Triple("released before", { releaseDate { isBefore(day(before1990)) } },
                { b -> b.metadata.releaseDate?.let { it < before1990 } == true }),
            Triple("deleted", { isDeleted() }, { it.deleted }),
            Triple("not deleted", { isNotDeleted() }, { !it.deleted }),
            Triple("any of two", { anyOf { seriesId { isEqualTo(bone) }; tag { isEqualTo("Neo-Tokyo") } } },
                { b -> b.seriesId == bone || "neo-tokyo" in b.metadata.tags.map { it.lowercase() } }),
        )
    }

    val seriesOrders = KomgaSort.KomgaSeriesSort.let {
        mapOf(
            "title" to it.byTitleAsc(), "title, down" to it.byTitleDesc(), "folder" to it.byFolderNameAsc(),
            "books" to it.byBooksCountAsc().and(it.byTitleAsc()), "released" to it.byReleaseDateDesc(),
        )
    }

    /** By more than one thing it is said this way, as on Browse: the client can't send two orders. */
    private fun by(properties: String) =
        KomgaSort.KomgaBooksSort(listOf(KomgaSort.Order(properties, KomgaSort.Direction.ASC)))

    val bookOrders = KomgaSort.KomgaBooksSort.let {
        mapOf(
            "title" to it.byTitleAsc(), "file, down" to it.byFileNameDesc(),
            "series and number" to by("series,metadata.numberSort"),
            "pages and title" to by("media.pagesCount,metadata.title"),
            "released" to it.byReleaseDateAsc(), "read" to it.byReadDateDesc(),
        )
    }

    /** Every list the filters offer to choose from, and what it says for one of the libraries or series. */
    suspend fun lists(): Map<String, List<String>> {
        val lists = api.referentialApi
        val two = listOf(comics, shorts)
        val one = listOf(shorts)
        val bone = series("Bone").id
        return mapOf(
            "genres" to lists.getGenres(two), "genres in one" to lists.getGenres(one),
            "tags" to lists.getTags(two), "tags in one" to lists.getTags(one),
            "series' tags" to lists.getSeriesTags(libraryId = comics),
            "books' tags" to lists.getBookTags(libraryIds = two),
            "books' tags of a series" to lists.getBookTags(seriesId = bone),
            "languages" to lists.getLanguages(two), "publishers" to lists.getPublishers(two),
            "publishers in one" to lists.getPublishers(one), "sharing labels" to lists.getSharingLabels(two),
            "age ratings" to lists.getAgeRatings(two), "age ratings in one" to lists.getAgeRatings(one),
            "years" to lists.getSeriesReleaseDates(two), "years in one" to lists.getSeriesReleaseDates(one),
            "writers" to lists.getAuthors(role = "writer", libraryIds = two, pageRequest = all).content.map { it.name },
            "authors in one" to lists.getAuthors(libraryIds = one, pageRequest = all).content.map { it.name },
            "authors of a series" to lists.getAuthors(seriesId = bone, pageRequest = all).content.map { it.name },
            "authors by name" to lists.getAuthors(search = "SMITH", libraryIds = two, pageRequest = all).content
                .map { it.name },
        )
    }

    companion object {
        /** The Komga client can't send these: it doesn't know how to write "is" with a text in it. */
        val CANNOT_BE_SENT = setOf("title is", "title isn't")

        val COMICS = listOf(
            "Bone/Bone 01.cbz", "Bone/Bone 02.cbz", "Bone/Bone 03.cbz",
            "akira/akira 1.cbz", "akira/akira 2.cbz",
            "Élan/Élan 1.cbz",
            "100% Wolf/100% Wolf 1.cbz", "100 Bullets/100 Bullets 1.cbz",
        )
        val SHORTS = listOf("Zot/Zot 1.cbz", "Nothing Known/Nothing Known 1.cbz")

        /** Real comics of a few small pages; some have more than others, so the order by pages is one of its own. */
        fun write(folder: File, books: List<String>) = books.forEachIndexed { index, book ->
            val file = folder.resolve(book).also { it.parentFile.mkdirs() }
            ZipOutputStream(file.outputStream()).use { zip ->
                repeat(2 + index * 3 % 5) { page ->
                    zip.putNextEntry(ZipEntry("$page.png"))
                    // every page another picture, so no two books are the same file
                    val picture = BufferedImage(20, 30, BufferedImage.TYPE_INT_RGB)
                    picture.setRGB(page, index, 0xFFFFFF)
                    picture.setRGB(books.size, 29, 0xFF0000)
                    ImageIO.write(picture, "png", zip)
                    zip.closeEntry()
                }
            }
        }
    }
}
