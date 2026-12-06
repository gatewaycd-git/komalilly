// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.search.allOfBooks
import snd.komelia.offline.local.BookCopyStore
import snd.komelia.offline.local.BookSidecarMetadata
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komelia.offline.local.SidecarAuthor
import snd.komelia.offline.local.SidecarLink
import snd.komelia.offline.local.UndoCheck
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadata
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Clock

private val logger = KotlinLogging.logger("snd.komelia.finder.BookDetailsSaver")

/** A Komga series' book undo copy, kept on this device per server (Komga has no folder next to its books for it). */
class KomgaBookCopyStore(
    private val copies: FindDetailsCopiesRepository,
    private val server: suspend () -> String,
) : BookCopyStore {
    override val isLocal = false
    override suspend fun read(seriesId: KomgaSeriesId) = copies.get(server(), seriesId.value, KIND)
    override suspend fun write(seriesId: KomgaSeriesId, copy: String) = copies.put(server(), seriesId.value, KIND, copy)
    override suspend fun delete(seriesId: KomgaSeriesId) = copies.delete(server(), seriesId.value, KIND)

    private companion object {
        const val KIND = "books-undo"
    }
}

/** One book's found details to save: the ticked fields as a request, and a cover when one was chosen. */
data class BookChange(
    val bookId: KomgaBookId,
    val request: KomgaBookMetadataUpdateRequest,
    val cover: ByteArray? = null,
    /** The book's details the comparison was made with: changed since by someone else, nothing is written. */
    val seen: KomgaBookMetadata? = null,
)

/** What one Find details save did to a series' books, so Undo can put all of them back at once. */
@Serializable
data class BooksUndoCopy(
    val format: String = FORMAT,
    val version: Int = 1,
    val savedAt: String,
    val source: String,
    val books: List<BookUndo>,
) {
    companion object {
        const val FORMAT = "komalilly-books-undo"
    }
}

/**
 * One book in a [BooksUndoCopy]: its file's fingerprint (so undo never puts details on a different file), which
 * fields the save changed, every field before and after, and the cover chosen.
 */
@Serializable
data class BookUndo(
    val bookId: String,
    val file: String,
    val size: Long,
    val sha256: String? = null,
    val fields: List<String>,
    val before: BookSidecarMetadata,
    val after: BookSidecarMetadata? = null,
    val previousThumbnailId: String? = null,
    val newThumbnailId: String? = null,
)

/**
 * Saves found details on a series' books, local or Komga alike (through the app's book API, which sends local books
 * to the offline library), with one undo for the lot. The order keeps every failure safe:
 * 1. every book is read fresh: one changed by someone else since the comparison stops the save, nothing written;
 * 2. the undo copy is kept;
 * 3. book by book, the cover goes up, then the ticked fields, each locked so a Komga refresh doesn't undo them.
 * If 3 fails, the books already done are put back; if even that fails, the undo copy stays and the save is reported
 * as partly done, so Undo can put it right later.
 */
class BookDetailsSaver(
    private val books: KomgaBookApi,
    private val storeFor: suspend (KomgaSeriesId) -> BookCopyStore,
    private val clock: Clock = Clock.System,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    suspend fun undoCopy(seriesId: KomgaSeriesId): BooksUndoCopy? = read(storeFor(seriesId), seriesId)

    /** The undo copy lives in the app (a Komga series), not next to the books: an uninstall loses it. */
    suspend fun keptInApp(seriesId: KomgaSeriesId): Boolean = !storeFor(seriesId).isLocal

    /** Saves [changes] on [seriesId]'s books. Throws [DetailsSaveProblem]. */
    suspend fun save(seriesId: KomgaSeriesId, changes: List<BookChange>, source: String) = mutex.withLock {
        if (changes.isEmpty()) return@withLock
        val store = storeFor(seriesId)
        // 1. as they are now
        val fresh = changes.map { c ->
            val book = call(store) { books.getOne(c.bookId) }
            if (c.seen != null && c.seen != book.metadata) throw DetailsSaveProblem.ChangedOnServer()
            val selected = call(store) { books.getThumbnails(c.bookId) }.firstOrNull { it.selected }?.id?.value
            BookUndo(
                bookId = c.bookId.value,
                file = book.url,
                size = book.sizeBytes,
                sha256 = book.fileHash.ifBlank { null },
                fields = fieldsOf(c.request),
                before = book.metadata.snapshot(),
                previousThumbnailId = selected.takeIf { c.cover != null },
            )
        }
        // 2. the undo copy: added to the one already there (books saved earlier, from the series or one by one), so
        // their undo isn't lost; a book saved again keeps what it had before the first save
        val earlier = read(store, seriesId)
        val savedAt = clock.now().toString()
        val done = fresh.toMutableList()
        fun merged() = merge(earlier, done, savedAt, source)
        write(store, seriesId, merged())

        // 3. book by book
        try {
            changes.forEachIndexed { i, c ->
                var entry = done[i]
                if (c.cover != null) {
                    val name = "cover." + coverExtension(c.cover)
                    val added = call(store) { books.uploadThumbnail(c.bookId, c.cover, name, selected = true) }
                    entry = entry.copy(newThumbnailId = added.id.value)
                    done[i] = entry
                    write(store, seriesId, merged())
                }
                if (entry.fields.isNotEmpty()) {
                    call(store) { books.updateMetadata(c.bookId, c.request.lockingWhatItSets()) }
                }
                val after = call(store) { books.getOne(c.bookId) }.metadata.snapshot()
                done[i] = entry.copy(after = after)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logger.warn { "Find details: saving books failed (${e::class.simpleName}), putting them back" }
            // only this save's books, to how they were just before it; the earlier undo copy is kept as it was
            if (runCatching { putBack(store, seriesId, done) }.isFailure) throw DetailsSaveProblem.PartlySaved()
            if (earlier == null) store.delete(seriesId) else write(store, seriesId, earlier)
            throw e as? DetailsSaveProblem ?: DetailsSaveProblem.CantWrite(e)
        }
        write(store, seriesId, merged())
    }

    /** [earlier]'s books with this save's [fresh] ones added; a book in both keeps its first "before". */
    private fun merge(earlier: BooksUndoCopy?, fresh: List<BookUndo>, savedAt: String, source: String): BooksUndoCopy {
        val byFile = fresh.associateBy { it.file }
        val kept = earlier?.books.orEmpty().map { old -> byFile[old.file]?.let { combine(old, it) } ?: old }
        val keptFiles = kept.map { it.file }.toSet()
        return BooksUndoCopy(
            savedAt = savedAt,
            source = source,
            books = kept + fresh.filter { it.file !in keptFiles },
        )
    }

    /**
     * A book saved twice: undo puts back what it had before the first save for the fields that save took, and what it
     * had before this one for the rest. The cover shown before the first cover change comes back.
     */
    private fun combine(old: BookUndo, new: BookUndo): BookUndo {
        val fields = (old.fields + new.fields).distinct()
        return new.copy(
            fields = fields,
            before = beforeOf(old, new.before),
            after = new.after,
            previousThumbnailId = if (old.newThumbnailId != null) old.previousThumbnailId else new.previousThumbnailId,
            newThumbnailId = new.newThumbnailId ?: old.newThumbnailId,
        )
    }

    /** [base] with [old]'s fields (and their locks) as they were before [old]'s save. */
    private fun beforeOf(old: BookUndo, base: BookSidecarMetadata): BookSidecarMetadata {
        val o = old.before
        val f = old.fields
        return base.copy(
            title = if ("title" in f) o.title else base.title,
            summary = if ("summary" in f) o.summary else base.summary,
            releaseDate = if ("releaseDate" in f) o.releaseDate else base.releaseDate,
            authors = if ("authors" in f) o.authors else base.authors,
            tags = if ("tags" in f) o.tags else base.tags,
            isbn = if ("isbn" in f) o.isbn else base.isbn,
            links = if ("links" in f) o.links else base.links,
            locked = base.locked.filter { it !in f } + o.locked.filter { it in f },
        )
    }

    /** What changed since the save: fields edited again, and book files replaced. */
    suspend fun checkUndo(seriesId: KomgaSeriesId): UndoCheck {
        val store = storeFor(seriesId)
        val undo = read(store, seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        val changedFields = mutableSetOf<String>()
        var changedBooks = 0
        val current = currentBooks(store, seriesId)
        for (b in undo.books) {
            val now = current[b.file] ?: continue
            if (fileChanged(b, now.sizeBytes, now.fileHash)) changedBooks++
            val after = b.after ?: continue
            val snapshot = now.metadata.snapshot()
            b.fields.filterTo(changedFields) { valueOf(snapshot, it) != valueOf(after, it) }
        }
        return UndoCheck(changedFields.toList(), changedBooks)
    }

    /** Puts every book in the undo copy back as it was, covers included, and drops the undo copy. */
    suspend fun undo(seriesId: KomgaSeriesId) = mutex.withLock {
        val store = storeFor(seriesId)
        val undo = read(store, seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        putBack(store, seriesId, undo.books)
        store.delete(seriesId)
    }

    /**
     * The series' own Undo (or Restore default), [series], with its books: they were matched within the entry the
     * series is linked to, and once the series' Undo takes that link away their own Undo can't be reached. So the
     * books go back first, and if they can't (server down, ...) the series is left alone and the problem thrown.
     */
    suspend fun undoWithSeries(seriesId: KomgaSeriesId, series: suspend () -> Unit) {
        try {
            undo(seriesId)
        } catch (_: DetailsSaveProblem.NothingToUndo) {
            // no books saved
        }
        series()
    }

    /** The undo entry for one book (found by its file, as ids change on a reinstall), or null when it has none. */
    suspend fun undoOf(seriesId: KomgaSeriesId, bookId: KomgaBookId): BookUndo? {
        val store = storeFor(seriesId)
        val undo = read(store, seriesId) ?: return null
        val file = call(store) { books.getOne(bookId) }.url
        return undo.books.firstOrNull { it.file == file }
    }

    /** Puts just [bookId] back as it was; the other books keep their undo. */
    suspend fun undoBook(seriesId: KomgaSeriesId, bookId: KomgaBookId) = mutex.withLock {
        val store = storeFor(seriesId)
        val undo = read(store, seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        val file = call(store) { books.getOne(bookId) }.url
        val entry = undo.books.firstOrNull { it.file == file } ?: throw DetailsSaveProblem.NothingToUndo()
        putBack(store, seriesId, listOf(entry))
        val rest = undo.books - entry
        if (rest.isEmpty()) store.delete(seriesId) else write(store, seriesId, undo.copy(books = rest))
    }

    /**
     * Each book's fields put back (with their locks as they were) and its old cover selected again. Only what differs
     * is written: after a failed save some books were never changed. A book whose file was replaced, or is gone, is
     * left alone: its details now belong to a different file. Books are found by their file, as a reinstall gives
     * every local book a new id.
     */
    private suspend fun putBack(store: BookCopyStore, seriesId: KomgaSeriesId, entries: List<BookUndo>) {
        val current = currentBooks(store, seriesId)
        for (b in entries.asReversed()) {
            val now = current[b.file] ?: continue
            val id = now.id
            if (fileChanged(b, now.sizeBytes, now.fileHash)) continue
            val snapshot = now.metadata.snapshot()
            val differs = b.fields.any { f ->
                valueOf(snapshot, f) != valueOf(b.before, f) || (f in snapshot.locked) != (f in b.before.locked)
            }
            if (differs) call(store) { books.updateMetadata(id, b.restoreRequest()) }
            if (b.newThumbnailId != null) putBackCover(store, id, b)
        }
    }

    /**
     * The cover the save chose is removed and the one before shown again. A reinstall gives a local book's covers new
     * ids (the chosen one is taken back from next to the book), so there the chosen cover is the uploaded one shown.
     */
    private suspend fun putBackCover(store: BookCopyStore, id: KomgaBookId, b: BookUndo) {
        val covers = call(store) { books.getThumbnails(id) }
        val added = covers.firstOrNull { it.id.value == b.newThumbnailId }
            ?: covers.firstOrNull { store.isLocal && it.selected && it.type == USER_UPLOADED }
        val previous = covers.firstOrNull { it.id.value == b.previousThumbnailId }
        previous?.let { call(store) { books.selectBookThumbnail(id, it.id) } }
        added?.let { call(store) { books.deleteBookThumbnail(id, it.id) } }
    }

    /** The series' books now, by file. */
    private suspend fun currentBooks(store: BookCopyStore, seriesId: KomgaSeriesId): Map<String, KomeliaBook> =
        call(store) {
            books.getBookList(
                allOfBooks { seriesId { isEqualTo(seriesId) } },
                pageRequest = KomgaPageRequest(size = MAX_BOOKS),
            ).content
        }.associateBy { it.url }

    private fun fileChanged(b: BookUndo, size: Long, hash: String): Boolean =
        size != b.size || (b.sha256 != null && hash.isNotBlank() && hash != b.sha256)

    /**
     * A book call: for a Komga book, no answer is [DetailsSaveProblem.ServerUnreachable], 401/403
     * [DetailsSaveProblem.NotAllowed] and any other error answer [DetailsSaveProblem.Refused] (logged with what Komga
     * said); for a local book, a failure is [DetailsSaveProblem.CantWrite].
     */
    private suspend fun <T> call(store: BookCopyStore, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: DetailsSaveProblem) {
        throw e
    } catch (e: ResponseException) {
        val status = e.response.status.value
        if (status == 401 || status == 403) throw DetailsSaveProblem.NotAllowed()
        val said = runCatching { e.response.bodyAsText().take(MAX_LOGGED_ANSWER) }.getOrDefault("")
        logger.warn { "Find details: Komga answered $status to ${e.response.call.request.url.encodedPath}: $said" }
        throw DetailsSaveProblem.Refused(status)
    } catch (e: Exception) {
        logger.info { "Find details: book call failed: ${e::class.simpleName}" }
        throw if (store.isLocal) DetailsSaveProblem.CantWrite(e) else DetailsSaveProblem.ServerUnreachable()
    }

    private suspend fun read(store: BookCopyStore, seriesId: KomgaSeriesId): BooksUndoCopy? {
        val text = store.read(seriesId) ?: return null
        return runCatching { json.decodeFromString<BooksUndoCopy>(text) }.getOrNull()
            ?.takeIf { it.format == BooksUndoCopy.FORMAT }
    }

    private suspend fun write(store: BookCopyStore, seriesId: KomgaSeriesId, copy: BooksUndoCopy) = try {
        store.write(seriesId, json.encodeToString(BooksUndoCopy.serializer(), copy))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw DetailsSaveProblem.CantWrite(e)
    }

    private fun valueOf(snapshot: BookSidecarMetadata, field: String) =
        json.encodeToJsonElement(BookSidecarMetadata.serializer(), snapshot).jsonObject[field]

    companion object {
        private const val MAX_LOGGED_ANSWER = 500
        private const val MAX_BOOKS = 1000
        private const val USER_UPLOADED = "USER_UPLOADED"

        /** The fields a request sets, by their sidecar names. */
        fun fieldsOf(r: KomgaBookMetadataUpdateRequest): List<String> = listOfNotNull(
            "title".takeIf { r.title !is PatchValue.Unset },
            "summary".takeIf { r.summary !is PatchValue.Unset },
            "releaseDate".takeIf { r.releaseDate !is PatchValue.Unset },
            "authors".takeIf { r.authors !is PatchValue.Unset },
            "tags".takeIf { r.tags !is PatchValue.Unset },
            "isbn".takeIf { r.isbn !is PatchValue.Unset },
            "links".takeIf { r.links !is PatchValue.Unset },
        )

        fun coverExtension(bytes: ByteArray): String = when {
            bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
            bytes.size > 11 && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() -> "webp"
            else -> "jpg"
        }
    }
}

/** Every field the edit sets is locked too, as Komga's own web app does, so a Komga refresh doesn't replace it. */
fun KomgaBookMetadataUpdateRequest.lockingWhatItSets(): KomgaBookMetadataUpdateRequest {
    fun lock(value: PatchValue<*>, current: PatchValue<Boolean>) =
        if (value is PatchValue.Unset) current else PatchValue.Some(true)
    return copy(
        titleLock = lock(title, titleLock),
        summaryLock = lock(summary, summaryLock),
        releaseDateLock = lock(releaseDate, releaseDateLock),
        authorsLock = lock(authors, authorsLock),
        tagsLock = lock(tags, tagsLock),
        isbnLock = lock(isbn, isbnLock),
        linksLock = lock(links, linksLock),
    )
}

/** Every field of a book as it is, with which are locked: the same form as a local book's metadata file. */
fun KomgaBookMetadata.snapshot(): BookSidecarMetadata {
    val locks = listOf(
        "title" to titleLock, "summary" to summaryLock, "number" to numberLock, "numberSort" to numberSortLock,
        "releaseDate" to releaseDateLock, "authors" to authorsLock, "tags" to tagsLock, "isbn" to isbnLock,
        "links" to linksLock,
    ).filter { it.second }.map { it.first }
    return BookSidecarMetadata(
        title = title,
        summary = summary,
        number = number,
        numberSort = numberSort,
        releaseDate = releaseDate?.toString(),
        authors = authors.map { SidecarAuthor(it.name, it.role) },
        tags = tags.sorted(),
        isbn = isbn,
        links = links.map { SidecarLink(it.label, it.url) },
        locked = locks,
    )
}

/** The request that puts [BookUndo.fields] back as they were before the save, locks included. */
fun BookUndo.restoreRequest(): KomgaBookMetadataUpdateRequest {
    val b = before
    fun lock(field: String) = if (field in fields) PatchValue.Some(field in b.locked) else PatchValue.Unset
    fun <T> value(field: String, v: T?): PatchValue<T> = when {
        field !in fields -> PatchValue.Unset
        v == null -> PatchValue.None
        else -> PatchValue.Some(v)
    }
    return KomgaBookMetadataUpdateRequest(
        title = value("title", b.title),
        titleLock = lock("title"),
        summary = value("summary", b.summary),
        summaryLock = lock("summary"),
        releaseDate = value("releaseDate", b.releaseDate?.let { kotlinx.datetime.LocalDate.parse(it) }),
        releaseDateLock = lock("releaseDate"),
        authors = value("authors", b.authors?.map { KomgaAuthor(it.name, it.role) }),
        authorsLock = lock("authors"),
        tags = value("tags", b.tags),
        tagsLock = lock("tags"),
        isbn = value("isbn", b.isbn),
        isbnLock = lock("isbn"),
        links = value("links", b.links?.map { KomgaWebLink(it.label, it.url) }),
        linksLock = lock("links"),
    )
}
