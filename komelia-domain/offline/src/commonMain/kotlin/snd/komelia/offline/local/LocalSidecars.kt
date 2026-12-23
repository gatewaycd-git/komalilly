// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import snd.komelia.offline.book.model.OfflineBookMetadata
import snd.komelia.offline.readprogress.OfflineReadProgress
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.R2Locator
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.series.KomgaAlternativeTitle
import snd.komga.client.series.KomgaSeriesStatus
import kotlin.time.Instant

/**
 * The metadata files that keep a local library's edits and reading progress next to the books, so they survive an
 * uninstall and can be read (or ignored) by other programs:
 *
 * - `Series/.komalilly/series.json`: the series' edited fields.
 * - `Series/.komalilly/<book file or folder name>.json`: a book's edited fields and its reading progress.
 * - `Series/series.json`: Mylar's series format, which Komga also reads. Used when there's no Komalilly series file.
 *
 * Only fields the user edited ("locked", as in Komga) are taken from a file; the rest keep following the books.
 *
 * fork (the user, 6 Dec): downloads also say what each folder above a series is, so any piece of them (the whole
 * download folder, one server's folder, one library's folder) added as a local library comes back right:
 * - `<download folder>/.komalilly/downloads.json`: this is Komalilly's download folder ([DownloadsSidecar]).
 * - `<server folder>/.komalilly/server.json`: which server, its name and colour, and whether it was kept
 *   ([ServerSidecar]).
 * - `<library folder>/.komalilly/library.json`: the library's name and the server it came from ([LibrarySidecar]).
 */
object LocalSidecars {
    const val FOLDER = ".komalilly"
    const val SERIES_FILE = "series.json"
    const val MYLAR_FILE = "series.json"

    const val DOWNLOADS_FILE = "downloads.json"
    const val SERVER_FILE = "server.json"
    const val LIBRARY_FILE = "library.json"
    /** fork (6 Dec): a folder of libraries you added: its name and colour ([FolderSidecar]). */
    const val GROUP_FILE = "folder.json"

    fun bookFileName(bookEntryName: String) = "$bookEntryName.json"

    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true // "format" and "version" always go into the file
        explicitNulls = false
    }

    fun parseBook(text: String): BookSidecar? = parse(text, BookSidecar.FORMAT)

    fun parseSeries(text: String): SeriesSidecar? = parse(text, SeriesSidecar.FORMAT)

    fun parseDownloads(text: String): DownloadsSidecar? = parse(text, DownloadsSidecar.FORMAT)

    fun parseServer(text: String): ServerSidecar? = parse(text, ServerSidecar.FORMAT)

    fun parseLibrary(text: String): LibrarySidecar? = parse(text, LibrarySidecar.FORMAT)

    fun parseFolder(text: String): FolderSidecar? = parse(text, FolderSidecar.FORMAT)

    private inline fun <reified T> parse(text: String, format: String): T? =
        if (!hasFormat(text, format)) null
        else runCatching { json.decodeFromString<T>(text.withoutMark()) }.getOrNull()

    /** fork (23 Dec): without the invisible mark some programs (Windows Notepad once) start a text file with. */
    private fun String.withoutMark() = removePrefix("\uFEFF")

    /** The JSON object [text] is; null when it isn't one, or can't be read. */
    private fun objectOf(text: String): JsonObject? =
        runCatching { json.parseToJsonElement(text.withoutMark()) as? JsonObject }.getOrNull()

    /** Our files say what they are; anything without that "format" (a Mylar series.json, say) isn't ours. */
    private fun hasFormat(text: String, format: String): Boolean = runCatching {
        objectOf(text)?.get("format")?.jsonPrimitive?.contentOrNull == format
    }.getOrDefault(false)

    /** A Mylar series.json ({"metadata": {"name", "description_text", "publisher", "status", ...}}). */
    fun parseMylar(text: String): SeriesSidecarMetadata? = runCatching {
        val metadata = objectOf(text)?.get("metadata")?.jsonObject ?: return null
        fun field(name: String) = metadata[name]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }
        SeriesSidecarMetadata(
            title = field("name"),
            summary = field("description_text") ?: field("description_formatted"),
            publisher = field("publisher"),
            status = when (field("status")?.lowercase()) {
                "ended" -> KomgaSeriesStatus.ENDED.name
                "continuing" -> KomgaSeriesStatus.ONGOING.name
                else -> null
            },
            totalBookCount = metadata["total_issues"]?.jsonPrimitive?.intOrNull,
            // Mylar's fields fill in a series but aren't edits: nothing is locked
            locked = emptyList(),
        )
    }.getOrNull()

    /**
     * The series' edits that Mylar's format can hold, merged into an existing Mylar series.json (its other fields
     * kept), so Komga sees them too. Null when no such field was edited: then the file isn't touched.
     *
     * fork (23 Dec): null too when the existing file can't be read as Mylar's (a comma too many, say): it was replaced
     * by a new one, and everything else in it was lost. The edits are in Komalilly's own file all the same.
     */
    fun mergeMylar(existing: String?, series: SeriesSidecarMetadata): String? {
        val edits = buildMap {
            series.title?.let { put("name", JsonPrimitive(it)) }
            series.summary?.let { put("description_text", JsonPrimitive(it)) }
            series.publisher?.let { put("publisher", JsonPrimitive(it)) }
            series.status?.let { status ->
                put("status", JsonPrimitive(if (status == KomgaSeriesStatus.ENDED.name) "Ended" else "Continuing"))
            }
            series.totalBookCount?.let { put("total_issues", JsonPrimitive(it)) }
        }
        if (edits.isEmpty()) return null
        val root = if (existing.isNullOrBlank()) JsonObject(emptyMap()) else objectOf(existing) ?: return null
        val metadata = when (val present = root["metadata"]) {
            null -> JsonObject(mapOf("type" to JsonPrimitive("comicSeries")))
            is JsonObject -> present
            else -> return null
        }
        val merged = JsonObject(root + ("metadata" to JsonObject(metadata + edits)))
        return json.encodeToString(JsonObject.serializer(), merged)
    }

    fun toJson(sidecar: BookSidecar): String = json.encodeToString(BookSidecar.serializer(), sidecar)
    fun toJson(sidecar: SeriesSidecar): String = json.encodeToString(SeriesSidecar.serializer(), sidecar)
    fun toJson(sidecar: DownloadsSidecar): String = json.encodeToString(DownloadsSidecar.serializer(), sidecar)
    fun toJson(sidecar: ServerSidecar): String = json.encodeToString(ServerSidecar.serializer(), sidecar)
    fun toJson(sidecar: LibrarySidecar): String = json.encodeToString(LibrarySidecar.serializer(), sidecar)
    fun toJson(sidecar: FolderSidecar): String = json.encodeToString(FolderSidecar.serializer(), sidecar)
}

@Serializable
data class BookSidecar(
    val format: String = FORMAT,
    val version: Int = 1,
    val metadata: BookSidecarMetadata? = null,
    val progress: SidecarProgress? = null,
    /** Where a downloaded book came from; absent for local library books. */
    val komga: SidecarKomgaSource? = null,
    /** The book file's fingerprint, so saved details only ever apply to this same file (see [SidecarFile]). */
    val file: SidecarFile? = null,
) {
    companion object {
        const val FORMAT = "komalilly-book"
    }
}

@Serializable
data class BookSidecarMetadata(
    val title: String? = null,
    val summary: String? = null,
    val number: String? = null,
    val numberSort: Float? = null,
    val releaseDate: String? = null,
    val authors: List<SidecarAuthor>? = null,
    val tags: List<String>? = null,
    val isbn: String? = null,
    val links: List<SidecarLink>? = null,
    /** The fields the user edited: title, summary, number, numberSort, releaseDate, authors, tags, isbn, links. */
    val locked: List<String> = emptyList(),
)

/**
 * A book file's fingerprint: its SHA-256 with the size and date it had when that was worked out. A file with the same
 * size and date is taken to be the same file without reading it again; any other is a different file.
 */
@Serializable
data class SidecarFile(val sha256: String, val size: Long, val modified: String)

@Serializable
data class SidecarAuthor(val name: String, val role: String)

@Serializable
data class SidecarLink(val label: String, val url: String)

@Serializable
data class SidecarProgress(
    val page: Int,
    val completed: Boolean,
    val readDate: String? = null,
    val modified: String? = null,
    /** Where an EPUB was left (Readium locator). */
    val locator: JsonObject? = null,
)

@Serializable
data class SeriesSidecar(
    val format: String = FORMAT,
    val version: Int = 1,
    val metadata: SeriesSidecarMetadata = SeriesSidecarMetadata(),
    /** Where a downloaded series came from; absent for local library series. */
    val komga: SidecarKomgaSource? = null,
) {
    companion object {
        const val FORMAT = "komalilly-series"
    }
}

@Serializable
data class SeriesSidecarMetadata(
    val title: String? = null,
    val titleSort: String? = null,
    val summary: String? = null,
    val status: String? = null,
    val readingDirection: String? = null,
    val publisher: String? = null,
    val ageRating: Int? = null,
    val language: String? = null,
    val genres: List<String>? = null,
    val tags: List<String>? = null,
    val totalBookCount: Int? = null,
    val alternateTitles: List<SidecarAlternateTitle>? = null,
    val links: List<SidecarLink>? = null,
    /** The fields the user edited; for a Mylar file, empty (its values fill in unlocked fields). */
    val locked: List<String> = emptyList(),
)

/** A Komga download's origin: the server and the ids there (bookId absent in a series file). */
@Serializable
data class SidecarKomgaSource(
    val server: String,
    val libraryId: String,
    val seriesId: String,
    val bookId: String? = null,
)

@Serializable
data class SidecarAlternateTitle(val label: String, val title: String)

/** Applies a book file: edited fields win and stay locked; everything else keeps the scanned values. */
fun OfflineBookMetadata.withSidecar(sidecar: BookSidecarMetadata): OfflineBookMetadata {
    val edits = Edits(sidecar.locked.toSet())
    val date = sidecar.releaseDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return copy(
        title = edits.take("title", sidecar.title, title),
        titleLock = edits.lock("title", titleLock),
        summary = edits.take("summary", sidecar.summary, summary),
        summaryLock = edits.lock("summary", summaryLock),
        number = edits.take("number", sidecar.number, number),
        numberLock = edits.lock("number", numberLock),
        numberSort = edits.take("numberSort", sidecar.numberSort, numberSort),
        numberSortLock = edits.lock("numberSort", numberSortLock),
        releaseDate = edits.takeNullable("releaseDate", date, releaseDate),
        releaseDateLock = edits.lock("releaseDate", releaseDateLock),
        authors = edits.take("authors", sidecar.authors?.map { KomgaAuthor(it.name, it.role) }, authors),
        authorsLock = edits.lock("authors", authorsLock),
        tags = edits.take("tags", sidecar.tags, tags),
        tagsLock = edits.lock("tags", tagsLock),
        isbn = edits.take("isbn", sidecar.isbn, isbn),
        isbnLock = edits.lock("isbn", isbnLock),
        links = edits.take("links", sidecar.links?.map { KomgaWebLink(it.label, it.url) }, links),
        linksLock = edits.lock("links", linksLock),
    )
}

/** Which fields a file says the user edited. */
private class Edits(private val locked: Set<String>) {
    val isMylar get() = locked.isEmpty()

    fun <T> take(field: String, value: T?, current: T): T = if (field in locked && value != null) value else current
    fun <T> takeNullable(field: String, value: T?, current: T?): T? = if (field in locked) value else current
    fun lock(field: String, current: Boolean): Boolean = current || field in locked

    /** A series field: an edit is taken; an unlocked value (Mylar) only where the user hasn't edited the field. */
    fun <T> fill(field: String, value: T?, current: T, currentLock: Boolean): T = when {
        value == null -> current
        field in locked -> value
        isMylar && !currentLock -> value
        else -> current
    }
}

/**
 * The edited (locked) fields of a book, as written to its file. [everything]: all fields, each marked as set
 * (a Komga download's file, so its details win over the file name when the folder becomes a local library).
 */
fun OfflineBookMetadata.toSidecar(everything: Boolean = false): BookSidecarMetadata {
    val locks = listOf(
        "title" to titleLock, "summary" to summaryLock, "number" to numberLock, "numberSort" to numberSortLock,
        "releaseDate" to releaseDateLock, "authors" to authorsLock, "tags" to tagsLock, "isbn" to isbnLock,
        "links" to linksLock,
    ).filter { everything || it.second }.map { it.first }
    val set = locks.toSet()
    return BookSidecarMetadata(
        title = title.takeIf { "title" in set },
        summary = summary.takeIf { "summary" in set },
        number = number.takeIf { "number" in set },
        numberSort = numberSort.takeIf { "numberSort" in set },
        releaseDate = releaseDate?.toString()?.takeIf { "releaseDate" in set },
        authors = authors.map { SidecarAuthor(it.name, it.role) }.takeIf { "authors" in set },
        tags = tags.takeIf { "tags" in set },
        isbn = isbn.takeIf { "isbn" in set },
        links = links.map { SidecarLink(it.label, it.url) }.takeIf { "links" in set },
        locked = locks,
    )
}

/** Applies a series file. A Mylar file (nothing locked) only fills fields the user hasn't edited. */
fun OfflineSeriesMetadata.withSidecar(sidecar: SeriesSidecarMetadata): OfflineSeriesMetadata {
    val e = Edits(sidecar.locked.toSet())
    val newStatus = sidecar.status?.let { s -> KomgaSeriesStatus.entries.firstOrNull { it.name == s } }
    val newDirection = sidecar.readingDirection?.let { d -> KomgaReadingDirection.entries.firstOrNull { it.name == d } }
    val newTitles = sidecar.alternateTitles?.map { KomgaAlternativeTitle(it.label, it.title) }
    return copy(
        title = e.fill("title", sidecar.title, title, titleLock),
        titleLock = e.lock("title", titleLock),
        titleSort = e.fill("titleSort", sidecar.titleSort, titleSort, titleSortLock),
        titleSortLock = e.lock("titleSort", titleSortLock),
        summary = e.fill("summary", sidecar.summary, summary, summaryLock),
        summaryLock = e.lock("summary", summaryLock),
        status = e.fill("status", newStatus, status, statusLock),
        statusLock = e.lock("status", statusLock),
        readingDirection = e.fill("readingDirection", newDirection, readingDirection, readingDirectionLock),
        readingDirectionLock = e.lock("readingDirection", readingDirectionLock),
        publisher = e.fill("publisher", sidecar.publisher, publisher, publisherLock),
        publisherLock = e.lock("publisher", publisherLock),
        ageRating = e.fill("ageRating", sidecar.ageRating, ageRating, ageRatingLock),
        ageRatingLock = e.lock("ageRating", ageRatingLock),
        language = e.fill("language", sidecar.language, language, languageLock),
        languageLock = e.lock("language", languageLock),
        genres = e.fill("genres", sidecar.genres, genres, genresLock),
        genresLock = e.lock("genres", genresLock),
        tags = e.fill("tags", sidecar.tags, tags, tagsLock),
        tagsLock = e.lock("tags", tagsLock),
        totalBookCount = e.fill("totalBookCount", sidecar.totalBookCount, totalBookCount, totalBookCountLock),
        totalBookCountLock = e.lock("totalBookCount", totalBookCountLock),
        alternateTitles = e.fill("alternateTitles", newTitles, alternateTitles, alternateTitlesLock),
        alternateTitlesLock = e.lock("alternateTitles", alternateTitlesLock),
        links = e.fill("links", sidecar.links?.map { KomgaWebLink(it.label, it.url) }, links, linksLock),
        linksLock = e.lock("links", linksLock),
    )
}

/** The edited (locked) fields of a series, as written to its file; [everything] as for books. */
fun OfflineSeriesMetadata.toSidecar(everything: Boolean = false): SeriesSidecarMetadata {
    val locks = listOf(
        "title" to titleLock, "titleSort" to titleSortLock, "summary" to summaryLock, "status" to statusLock,
        "readingDirection" to readingDirectionLock, "publisher" to publisherLock, "ageRating" to ageRatingLock,
        "language" to languageLock, "genres" to genresLock, "tags" to tagsLock,
        "totalBookCount" to totalBookCountLock, "alternateTitles" to alternateTitlesLock, "links" to linksLock,
    ).filter { everything || it.second }.map { it.first }.toSet()
    return SeriesSidecarMetadata(
        title = title.takeIf { "title" in locks },
        titleSort = titleSort.takeIf { "titleSort" in locks },
        summary = summary.takeIf { "summary" in locks },
        status = status.name.takeIf { "status" in locks },
        readingDirection = readingDirection?.name?.takeIf { "readingDirection" in locks },
        publisher = publisher.takeIf { "publisher" in locks },
        ageRating = ageRating.takeIf { "ageRating" in locks },
        language = language.takeIf { "language" in locks },
        genres = genres.takeIf { "genres" in locks },
        tags = tags.takeIf { "tags" in locks },
        totalBookCount = totalBookCount.takeIf { "totalBookCount" in locks },
        alternateTitles = alternateTitles.map { SidecarAlternateTitle(it.label, it.title) }
            .takeIf { "alternateTitles" in locks },
        links = links.map { SidecarLink(it.label, it.url) }.takeIf { "links" in locks },
        locked = locks.toList(),
    )
}

fun SidecarProgress.toReadProgress(bookId: KomgaBookId, fallback: Instant): OfflineReadProgress {
    val modifiedAt = modified?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: fallback
    return OfflineReadProgress(
        bookId = bookId,
        userId = LocalDevice.USER_ID,
        page = page,
        completed = completed,
        readDate = readDate?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: modifiedAt,
        deviceId = "",
        deviceName = "",
        locator = locator?.let { element ->
            runCatching { LocalSidecars.json.decodeFromJsonElement(R2Locator.serializer(), element) }.getOrNull()
        },
        createdDate = modifiedAt,
        lastModifiedDate = modifiedAt,
    )
}

fun OfflineReadProgress.toSidecar() = SidecarProgress(
    page = page,
    completed = completed,
    readDate = readDate.toString(),
    modified = lastModifiedDate.toString(),
    locator = locator?.let { LocalSidecars.json.encodeToJsonElement(R2Locator.serializer(), it) as? JsonObject },
)

/** fork (6 Dec): marks Komalilly's download folder (its servers' folders are directly inside it). */
@Serializable
data class DownloadsSidecar(
    val format: String = FORMAT,
    val version: Int = 1,
) {
    companion object {
        const val FORMAT = "komalilly-downloads"
    }
}

/** fork (6 Dec): a server's download folder: which server, how it looked, and whether it was kept after removal. */
@Serializable
data class ServerSidecar(
    val format: String = FORMAT,
    val version: Int = 1,
    val url: String,
    val name: String? = null,
    /** ARGB; absent when none was chosen. */
    val colour: Long? = null,
    /** Removed from the app with its downloads kept as local libraries (the folder is renamed "<name> (kept)"). */
    val kept: Boolean = false,
) {
    companion object {
        const val FORMAT = "komalilly-server"
    }
}

/**
 * fork (6 Dec): a library's folder: its name, the server it was downloaded from (if it was), and the colour you gave
 * it in the app (ARGB; absent when none was chosen).
 */
@Serializable
data class LibrarySidecar(
    val format: String = FORMAT,
    val version: Int = 1,
    val name: String,
    val komga: SidecarLibrarySource? = null,
    val colour: Long? = null,
) {
    companion object {
        const val FORMAT = "komalilly-library"
    }
}

/** fork (6 Dec): a folder of libraries you added: the name and colour you gave it (absent: none given). */
@Serializable
data class FolderSidecar(
    val format: String = FORMAT,
    val version: Int = 1,
    val name: String? = null,
    val colour: Long? = null,
) {
    companion object {
        const val FORMAT = "komalilly-folder"
    }
}

/** Where a downloaded library came from: the server (with its name and colour then) and the library's id there. */
@Serializable
data class SidecarLibrarySource(
    val server: String,
    val libraryId: String,
    val serverName: String? = null,
    val serverColour: Long? = null,
)
