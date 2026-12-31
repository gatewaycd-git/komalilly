// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import kotlinx.serialization.json.Json
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komga.client.book.KomgaBook
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.Page
import snd.komga.client.common.Pageable
import snd.komga.client.common.Sort
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.series.KomgaSeries
import kotlin.time.Instant

/** Komga objects for the view-model tests, made from JSON as Komga sends it (the models have many fields). */
object TestData {
    private val json = Json { ignoreUnknownKeys = true }
    const val DATE = "2026-11-27T08:00:00Z"

    fun library(id: String, name: String = id): KomgaLibrary = json.decodeFromString(
        """
        {"id":"$id","name":"$name","root":"/comics",
        "importComicInfoBook":true,"importComicInfoSeries":true,"importComicInfoCollection":true,
        "importComicInfoReadList":true,"importComicInfoSeriesAppendVolume":true,"importEpubBook":true,
        "importEpubSeries":true,"importMylarSeries":true,"importLocalArtwork":true,"importBarcodeIsbn":false,
        "scanForceModifiedTime":false,"scanInterval":"DAILY","scanOnStartup":false,"scanCbx":true,"scanPdf":true,
        "scanEpub":true,"scanDirectoryExclusions":[],"repairExtensions":false,"convertToCbz":false,
        "emptyTrashAfterScan":false,"seriesCover":"FIRST","hashFiles":true,"hashPages":false,"hashKoreader":false,
        "analyzeDimensions":true,"oneshotsDirectory":null,"unavailable":false}
        """
    )

    fun series(
        id: String,
        library: String = "l1",
        title: String = id,
        tags: List<String> = emptyList(),
        direction: String = "LEFT_TO_RIGHT",
    ) =
        KomeliaSeries(
            json.decodeFromString<KomgaSeries>(
                """
                {"id":"$id","libraryId":"$library","name":"$title",
                "url":"/comics/$title","created":"$DATE","lastModified":"$DATE","fileLastModified":"$DATE",
                "booksCount":3,"booksReadCount":0,"booksUnreadCount":3,"booksInProgressCount":0,
                "metadata":{"status":"ONGOING","statusLock":false,"title":"$title","titleLock":false,
                "titleSort":"$title","titleSortLock":false,"summary":"","summaryLock":false,
                "readingDirection":"$direction","readingDirectionLock":false,"publisher":"","publisherLock":false,
                "ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],
                "genresLock":false,"tags":${tags.joinToString(",", "[", "]") { "\"$it\"" }},"tagsLock":false,
                "totalBookCount":null,"totalBookCountLock":false,
                "sharingLabels":[],"sharingLabelsLock":false,"links":[],"linksLock":false,"alternateTitles":[],
                "alternateTitlesLock":false,"created":"$DATE","lastModified":"$DATE"},
                "booksMetadata":{"authors":[],"tags":[],"releaseDate":null,"summary":"","summaryNumber":"",
                "created":"$DATE","lastModified":"$DATE"},
                "deleted":false,"oneshot":false}
                """
            ),
        )

    /**
     * A book; [progress] is null (unread), or the page reached and when, with [completed] for finished books.
     * [downloaded] marks it as on this device.
     */
    fun book(
        id: String,
        series: String = "s1",
        number: Float = 1f,
        library: String = "l1",
        progress: Pair<Int, String>? = null,
        completed: Boolean = false,
        downloaded: Boolean = false,
    ): KomeliaBook {
        val readProgress = progress?.let { (page, at) ->
            """{"page":$page,"completed":$completed,"readDate":"$at","created":"$at","lastModified":"$at",
            "deviceId":"","deviceName":""}"""
        } ?: "null"
        val book = KomeliaBook(
            komgaBook(id, series, number, library, readProgress),
            localFileLastModified = if (downloaded) Instant.parse(DATE) else null,
            remoteFileUnavailable = false,
        )
        return if (downloaded) book.copy(downloaded = true) else book
    }

    /** A book as Komga tells of it. */
    fun komgaBook(
        id: String,
        series: String = "s1",
        number: Float = 1f,
        library: String = "l1",
        readProgress: String = "null",
    ): KomgaBook = json.decodeFromString(
        """
        {"id":"$id","seriesId":"$series","seriesTitle":"$series","libraryId":"$library","name":"$id",
        "url":"/$id.cbz","number":${number.toInt()},"created":"$DATE","lastModified":"$DATE",
        "fileLastModified":"$DATE","sizeBytes":1,"size":"1 B",
        "media":{"status":"READY","mediaType":"application/zip","pagesCount":10,"comment":"",
        "epubDivinaCompatible":false,"epubIsKepub":false,"mediaProfile":"DIVINA"},
        "metadata":{"title":"$id","titleLock":false,"summary":"","summaryLock":false,"number":"$number",
        "numberLock":false,"numberSort":$number,"numberSortLock":false,"releaseDate":null,
        "releaseDateLock":false,"authors":[],"authorsLock":false,"tags":[],"tagsLock":false,"isbn":"",
        "isbnLock":false,"links":[],"linksLock":false,"created":"$DATE","lastModified":"$DATE"},
        "readProgress":$readProgress,"deleted":false,"fileHash":"","oneshot":false}
        """
    )

    fun <T> page(items: List<T>, total: Int = items.size): Page<T> {
        val sort = Sort(sorted = true, unsorted = false, empty = false)
        return Page(
            content = items,
            pageable = Pageable(sort, pageNumber = 0, pageSize = items.size, offset = 0, paged = true, unpaged = false),
            totalElements = total, totalPages = 1, last = true, number = 0, sort = sort, first = true,
            numberOfElements = items.size, size = items.size, empty = items.isEmpty(),
        )
    }

    /** The part of [all] that [request] asks for, as Komga cuts a list. */
    fun <T> cut(all: List<T>, request: KomgaPageRequest?): Page<T> {
        val whole = page(all)
        if (request?.unpaged == true) return whole
        val size = request?.size ?: 20
        val number = request?.pageIndex ?: 0
        return whole.copy(
            content = all.drop(number * size).take(size), number = number, totalPages = (all.size + size - 1) / size,
        )
    }
}
