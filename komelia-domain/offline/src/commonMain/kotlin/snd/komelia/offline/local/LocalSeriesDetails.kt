// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.local.repository.LocalLibraryRepository
import snd.komelia.offline.series.actions.SeriesUpdateMetadataAction
import snd.komelia.offline.series.model.OfflineSeries
import snd.komelia.offline.series.model.OfflineSeriesMetadata
import snd.komelia.offline.series.model.OfflineThumbnailSeries
import snd.komelia.offline.series.repository.OfflineSeriesMetadataRepository
import snd.komelia.offline.series.repository.OfflineSeriesRepository
import snd.komelia.offline.series.repository.OfflineThumbnailSeriesRepository
import snd.komga.client.common.KomgaReadingDirection
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.PatchValue
import snd.komga.client.series.KomgaAlternativeTitle
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import snd.komga.client.series.KomgaSeriesStatus
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val logger = KotlinLogging.logger { }

/**
 * Why Find details couldn't save (or put back) details on a series. Nothing was changed, except for
 * [PartlySaved].
 */
sealed class DetailsSaveProblem(message: String) : Exception(message) {
    /** The library's folder isn't there: a card or drive taken out, or the app's access to it removed. */
    class FolderMissing : DetailsSaveProblem("The series folder can't be reached")

    /** Writing next to the books failed: the storage is full or read-only. */
    class CantWrite(cause: Throwable) : DetailsSaveProblem("Can't write in the series folder: ${cause.message}")

    /** There's no undo copy (already undone, or never saved). */
    class NothingToUndo : DetailsSaveProblem("Nothing to undo")

    /** Komga didn't answer (down, or no connection). */
    class ServerUnreachable : DetailsSaveProblem("The server can't be reached")

    /**
     * Komga answered with an error other than "not allowed" (a 400 for a value it won't take, a 413 for a cover too
     * big, a 500): it's there, so this isn't [ServerUnreachable].
     */
    class Refused(val status: Int) : DetailsSaveProblem("The server turned the change down (HTTP $status)")

    /** Komga refused: the signed-in user isn't (or is no longer) an admin. */
    class NotAllowed : DetailsSaveProblem("Only an admin can change series on this server")

    /** Someone changed the series on the server since the comparison was made: look again first. */
    class ChangedOnServer : DetailsSaveProblem("The series was changed on the server meanwhile")

    /**
     * Komga stopped answering halfway and what was done couldn't be put back: the series may be partly changed. The
     * undo copy is kept, so Undo puts it right once the server answers again.
     */
    class PartlySaved : DetailsSaveProblem("The series may be partly changed")
}

/**
 * Saving found details on a series, with undo and restore: [LocalSeriesDetails] for local libraries (copies next to
 * the books), `KomgaSeriesDetails` for Komga series (copies in the app's database). Each throws [DetailsSaveProblem].
 */
interface DetailsSaver {
    suspend fun undoCopy(seriesId: KomgaSeriesId): DetailsUndoCopy?
    suspend fun originalCopy(seriesId: KomgaSeriesId): DetailsUndoCopy?

    /**
     * Saves [request] (the ticked fields) and [cover]. [seen] is the series' details the comparison was made with:
     * a Komga series changed since by someone else isn't overwritten ([DetailsSaveProblem.ChangedOnServer]).
     */
    suspend fun save(
        seriesId: KomgaSeriesId,
        request: KomgaSeriesMetadataUpdateRequest,
        cover: ByteArray?,
        source: String,
        sourceUrl: String?,
        seen: KomgaSeriesMetadata? = null,
    )

    suspend fun checkUndo(seriesId: KomgaSeriesId): UndoCheck
    suspend fun undo(seriesId: KomgaSeriesId)
    suspend fun restoreOriginal(seriesId: KomgaSeriesId)
}

/**
 * What "Find details" saved on a local series, kept as `Series/.komalilly/find-details-undo.json` so it can be put back
 * after a restart or a reinstall. [before] holds every field as it was (and which were edited, "locked", then);
 * [after] the same just after saving, to notice later changes. [fields] are the ones the save changed.
 */
@Serializable
data class DetailsUndoCopy(
    val format: String = FORMAT,
    val version: Int = 1,
    val savedAt: String,
    /** Where the details came from: the source's name and the series' page there. */
    val source: String,
    val sourceUrl: String? = null,
    val fields: List<String>,
    val before: SeriesSidecarMetadata,
    val after: SeriesSidecarMetadata? = null,
    val cover: CoverUndo? = null,
    /** The series' books when the details were saved, with their fingerprints where already worked out. */
    val books: List<UndoBook> = emptyList(),
    /** This save was the series' first Find details save: undoing it leaves nothing to restore either. */
    val first: Boolean = false,
    /** In an original copy of a Komga series: every cover Find details uploaded since, removed by restore. */
    val addedCoverIds: List<String> = emptyList(),
) {
    companion object {
        const val FORMAT = "komalilly-details-undo"
    }
}

/**
 * A cover saved by Find details: [file] in `.komalilly` (and [newThumbnailId] in the app); what was shown before is
 * [previousThumbnailId] (a cover the app had) or, failing that, the earlier saved cover kept as [previousFile].
 */
@Serializable
data class CoverUndo(
    val file: String,
    val newThumbnailId: String? = null,
    val previousThumbnailId: String? = null,
    val previousFile: String? = null,
)

@Serializable
data class UndoBook(val key: String, val size: Long, val modified: Long, val sha256: String? = null)

/** What changed since details were saved, for undo to ask about first. Empty: nothing, undo can go ahead. */
data class UndoCheck(val changedFields: List<String>, val changedBooks: Int) {
    val isClear get() = changedFields.isEmpty() && changedBooks == 0
}

/**
 * Saves found details on a local library's series, with undo. The order makes a failure at any point safe:
 * 1. the undo copy is written next to the books first (a full or missing folder stops everything here);
 * 2. the new cover is written next to it, then taken into the app;
 * 3. the ticked fields go through the normal edit path, which writes `series.json` too.
 * If 2 or 3 fail, what was already done is put back. Book fingerprints are worked out afterwards, in the background.
 * One save or undo at a time.
 */
class LocalSeriesDetails(
    private val access: LocalFolderAccess,
    private val localLibraries: LocalLibraryRepository,
    private val series: OfflineSeriesRepository,
    private val seriesMetadata: OfflineSeriesMetadataRepository,
    private val books: OfflineBookRepository,
    private val thumbnails: OfflineThumbnailSeriesRepository,
    private val updateMetadata: SeriesUpdateMetadataAction,
    private val writer: LocalSidecarWriter,
    private val events: MutableSharedFlow<KomgaEvent>,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val io: CoroutineDispatcher = localIoDispatcher,
) : DetailsSaver {
    private val mutex = Mutex()
    private val fingerprintMutex = Mutex()

    /** Whether [seriesId] belongs to a local library (only those can be saved to here). */
    suspend fun isLocal(seriesId: KomgaSeriesId): Boolean {
        val found = series.find(seriesId) ?: return false
        return localLibraries.find(found.libraryId) != null
    }

    /** The undo copy of the last Find details save on the series, or null. */
    override suspend fun undoCopy(seriesId: KomgaSeriesId): DetailsUndoCopy? {
        val found = series.find(seriesId) ?: return null
        return withContext(io) { readCopy(found, UNDO_FILE) }
    }

    /**
     * The original copy: the series as it was before its first Find details save (every field, and which cover it
     * had), with [DetailsUndoCopy.fields] grown to every field any save since changed. Null when Find details never
     * saved on it, or it was restored or the first save undone.
     */
    override suspend fun originalCopy(seriesId: KomgaSeriesId): DetailsUndoCopy? {
        val found = series.find(seriesId) ?: return null
        return withContext(io) { readCopy(found, ORIGINAL_FILE) }
    }

    /**
     * Saves [request] (the ticked fields) and [cover] on the series. [source] and [sourceUrl] say where they came from.
     * Throws [DetailsSaveProblem] with nothing changed.
     */
    override suspend fun save(
        seriesId: KomgaSeriesId,
        request: KomgaSeriesMetadataUpdateRequest,
        cover: ByteArray?,
        source: String,
        sourceUrl: String?,
        seen: KomgaSeriesMetadata?,
    ) = mutex.withLock {
        val found = series.find(seriesId) ?: throw DetailsSaveProblem.FolderMissing()
        val metadata = checkNotNull(seriesMetadata.find(seriesId)) { "Series $seriesId has no details" }
        if (!access.isReachable(found.url)) throw DetailsSaveProblem.FolderMissing()
        val bookList = books.findAllNotDeleted(seriesId)

        // 1. the undo copy, before anything changes
        val previousSelected = thumbnails.findSelectedBySeriesId(seriesId)
        val coverFile = cover?.let { "cover." + imageExtension(it) }
        var undo = DetailsUndoCopy(
            savedAt = clock.now().toString(),
            source = source,
            sourceUrl = sourceUrl,
            fields = fieldsOf(request),
            before = metadata.snapshot(),
            cover = coverFile?.let { CoverUndo(file = it, previousThumbnailId = previousSelected?.id?.value) },
            books = bookList.map { it.toUndoBook() },
        )
        val folder = writeOrFail { metadataFolder(found) }
        val originalBefore = withContext(io) { readCopy(found, ORIGINAL_FILE) }
        writeOrFail { writeCopy(folder, UNDO_FILE, undo) }

        try {
            // 2. the cover: kept next to the books (an earlier one kept for undo), then shown in the app
            if (cover != null && coverFile != null) {
                val earlier = writeOrFail { keepEarlierCover(folder) }
                undo = undo.copy(cover = undo.cover?.copy(previousFile = earlier))
                writeOrFail {
                    coverFiles(folder).filter { it != coverFile }.forEach { access.deleteFile(folder, it) }
                    access.writeFile(folder, coverFile, cover)
                }
                val added = addCover(seriesId, cover)
                undo = undo.copy(cover = undo.cover?.copy(newThumbnailId = added.id.value))
            }
            // 3. the fields, through the normal edit path; series.json is written straight away so a failure shows
            if (undo.fields.isNotEmpty()) updateMetadata.run(seriesId, request)
            writeOrFail { writer.writeSeries(seriesId) }
            undo = undo.copy(after = seriesMetadata.find(seriesId)?.snapshot(), first = originalBefore == null)
            // 4. the original copy: made by the first save, then told which fields each later save changes
            writeOrFail { writeCopy(folder, ORIGINAL_FILE, originalAfter(originalBefore, undo, previousSelected)) }
            writeOrFail { writeCopy(folder, UNDO_FILE, undo) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logger.warn(e) { "Find details: saving failed, putting the series back" }
            runCatching { putBack(found, undo) }.onFailure { logger.warn(it) { "Can't put the series back" } }
            // nothing was saved, so there's nothing to undo, and the original copy stays as it was
            runCatching {
                withContext(io) {
                    access.deleteFile(folder, UNDO_FILE)
                    if (originalBefore == null) access.deleteFile(folder, ORIGINAL_FILE)
                    else writeCopy(folder, ORIGINAL_FILE, originalBefore)
                }
            }
            throw e as? DetailsSaveProblem ?: DetailsSaveProblem.CantWrite(e)
        }
        events.emit(KomgaEvent.SeriesChanged(seriesId, found.libraryId))
        scope.launch { fingerprint(seriesId) }
        Unit
    }

    /** What changed since the save: fields edited again, and books whose files were replaced. */
    override suspend fun checkUndo(seriesId: KomgaSeriesId): UndoCheck {
        val found = series.find(seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        val undo = withContext(io) { readCopy(found, UNDO_FILE) } ?: throw DetailsSaveProblem.NothingToUndo()
        val now = seriesMetadata.find(seriesId)?.snapshot()
        val changedFields = undo.after?.let { after ->
            if (now == null) emptyList() else undo.fields.filter { valueOf(now, it) != valueOf(after, it) }
        }.orEmpty()
        val current = books.findAllNotDeleted(seriesId).associateBy { it.url }
        val changedBooks = undo.books.count { saved ->
            val book = current[saved.key] ?: return@count false
            val same = book.sizeBytes == saved.size && book.localFileLastModified.epochSeconds == saved.modified
            !same && (saved.sha256 == null || book.fileHash.isBlank() || saved.sha256 != book.fileHash)
        }
        return UndoCheck(changedFields, changedBooks)
    }

    /** Puts back what the series had before the last Find details save, cover included, and drops the undo copy. */
    override suspend fun undo(seriesId: KomgaSeriesId) = mutex.withLock {
        val found = series.find(seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        if (!access.isReachable(found.url)) throw DetailsSaveProblem.FolderMissing()
        val undo = withContext(io) { readCopy(found, UNDO_FILE) } ?: throw DetailsSaveProblem.NothingToUndo()
        val metadata = checkNotNull(seriesMetadata.find(seriesId)) { "Series $seriesId has no details" }
        try {
            putBack(found, undo)
            val folder = writeOrFail { metadataFolder(found) }
            writeOrFail {
                access.deleteFile(folder, UNDO_FILE)
                // the first save undone: the series is as it was before Find details
                if (undo.first) access.deleteFile(folder, ORIGINAL_FILE)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            throw e as? DetailsSaveProblem ?: DetailsSaveProblem.CantWrite(e)
        }
        events.emit(KomgaEvent.SeriesChanged(seriesId, found.libraryId))
    }

    /**
     * Restore default: every field any Find details save changed goes back to what it was before the first one, the
     * covers Find details saved are removed (the cover from before comes back), and both copies are dropped.
     */
    override suspend fun restoreOriginal(seriesId: KomgaSeriesId) = mutex.withLock {
        val found = series.find(seriesId) ?: throw DetailsSaveProblem.NothingToUndo()
        if (!access.isReachable(found.url)) throw DetailsSaveProblem.FolderMissing()
        val original = withContext(io) { readCopy(found, ORIGINAL_FILE) } ?: throw DetailsSaveProblem.NothingToUndo()
        val metadata = checkNotNull(seriesMetadata.find(seriesId)) { "Series $seriesId has no details" }
        try {
            if (original.fields.isNotEmpty()) updateMetadata.run(seriesId, original.restoreRequest())
            // a local series' own cover can only have come from Find details
            val keep = original.cover?.previousThumbnailId
            thumbnails.findAllBySeriesIdAndType(seriesId, OfflineThumbnailSeries.Type.USER_UPLOADED)
                .filter { it.id.value != keep }
                .forEach { thumbnails.delete(it.id) }
            keep?.let { thumbnails.find(KomgaThumbnailId(it)) }?.let { thumbnails.markSelected(it) }
            val folder = writeOrFail { metadataFolder(found) }
            writeOrFail {
                access.list(folder)
                    .filter { !it.isDirectory }
                    .filter { LocalCoverFile.isCover(it.name) || it.name.startsWith(EARLIER_PREFIX) }
                    .forEach { access.deleteFile(folder, it.name) }
                access.deleteFile(folder, UNDO_FILE)
                access.deleteFile(folder, ORIGINAL_FILE)
            }
            writeOrFail { writer.writeSeries(seriesId) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            throw e as? DetailsSaveProblem ?: DetailsSaveProblem.CantWrite(e)
        }
        events.emit(KomgaEvent.SeriesChanged(seriesId, found.libraryId))
    }

    /** The original copy after a save: a new one from the first save, or the old one with this save's fields added. */
    private fun originalAfter(
        old: DetailsUndoCopy?,
        save: DetailsUndoCopy,
        previousSelected: OfflineThumbnailSeries?,
    ): DetailsUndoCopy = old?.copy(fields = (old.fields + save.fields).distinct())
        ?: save.copy(
            after = null,
            first = true,
            cover = CoverUndo(file = "", previousThumbnailId = previousSelected?.id?.value),
        )

    /** The undo copy's fields and cover put back, as far as they were applied. */
    private suspend fun putBack(found: OfflineSeries, undo: DetailsUndoCopy) {
        if (undo.fields.isNotEmpty()) updateMetadata.run(found.id, undo.restoreRequest())
        undo.cover?.let { putBackCover(found, it) }
        writeOrFail { writer.writeSeries(found.id) }
    }

    private suspend fun putBackCover(found: OfflineSeries, cover: CoverUndo) {
        val folder = metadataFolder(found)
        val saved = withContext(io) {
            access.list(folder).firstOrNull { it.name == cover.file }?.let { access.readBytes(it.key) }
        }
        val ours = cover.newThumbnailId?.let { thumbnails.find(KomgaThumbnailId(it)) }
            // after a reinstall the app took the saved cover back in under a new id: known by its bytes
            ?: thumbnails.findSelectedBySeriesId(found.id)?.takeIf { t ->
                saved != null && t.type == OfflineThumbnailSeries.Type.USER_UPLOADED && t.thumbnail.contentEquals(saved)
            }
        ours?.let { thumbnails.delete(it.id) }
        val previous = cover.previousThumbnailId?.let { thumbnails.find(KomgaThumbnailId(it)) }
        withContext(io) { access.deleteFile(folder, cover.file) }
        val earlier = cover.previousFile?.let { name ->
            withContext(io) {
                access.list(folder).firstOrNull { it.name == name }?.let { access.readBytes(it.key) }
            }
        }
        if (earlier != null && cover.previousFile != null) {
            val restoredName = cover.previousFile.removePrefix(EARLIER_PREFIX)
            withContext(io) {
                access.writeFile(folder, restoredName, earlier)
                access.deleteFile(folder, cover.previousFile)
            }
        }
        when {
            previous != null -> thumbnails.markSelected(previous)
            earlier != null -> addCover(found.id, earlier)
        }
    }


    /** Works out the fingerprints the series' books don't have yet, one book at a time, and keeps them. */
    suspend fun fingerprint(seriesId: KomgaSeriesId) = fingerprintMutex.withLock {
        books.findAllNotDeleted(seriesId)
            .filter { it.fileHash.isBlank() && it.fileDownloaded }
            .forEach { fingerprintOne(it) }
    }

    private suspend fun fingerprintOne(book: OfflineBook) {
        val hash = try {
            withContext(io) { access.sha256(book.url) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logger.warn { "Can't fingerprint a book: ${e::class.simpleName}" }
            null
        } ?: return
        // the file may have been replaced while it was read: only keep it for the file that was read
        val now = books.find(book.id) ?: return
        if (now.sizeBytes != book.sizeBytes || now.localFileLastModified != book.localFileLastModified) return
        books.save(now.copy(fileHash = hash))
        runCatching { writer.writeBook(book.id) }.onFailure { e ->
            if (e is CancellationException) throw e
            logger.warn(e) { "Can't write a book's fingerprint" }
        }
    }

    private suspend fun addCover(seriesId: KomgaSeriesId, bytes: ByteArray): OfflineThumbnailSeries {
        val thumbnail = OfflineThumbnailSeries(
            id = KomgaThumbnailId(Uuid.random().toHexDashString()),
            seriesId = seriesId,
            type = OfflineThumbnailSeries.Type.USER_UPLOADED,
            selected = true,
            mediaType = "image/" + imageExtension(bytes).replace("jpg", "jpeg"),
            fileSize = bytes.size.toLong(),
            width = 0,
            height = 0,
            url = null,
            thumbnail = bytes,
        )
        thumbnails.save(thumbnail)
        thumbnails.markSelected(thumbnail)
        return thumbnail
    }

    /**
     * The cover an earlier save left is kept as `before-cover.*`, so undoing this save brings it back (undo goes back
     * one save). The name kept, or null when there was none.
     */
    private suspend fun keepEarlierCover(folder: String): String? {
        val entries = access.list(folder)
        entries.filter { it.name.startsWith(EARLIER_PREFIX) }.forEach { access.deleteFile(folder, it.name) }
        val current = coverFiles(folder).firstOrNull() ?: return null
        val entry = entries.first { it.name == current }
        val name = EARLIER_PREFIX + current
        access.writeFile(folder, name, access.readBytes(entry.key))
        return name
    }

    private suspend fun coverFiles(folder: String): List<String> =
        access.list(folder).filter { !it.isDirectory && LocalCoverFile.isCover(it.name) }.map { it.name }

    private suspend fun metadataFolder(found: OfflineSeries): String = withContext(io) {
        access.childFolder(found.url, LocalSidecars.FOLDER, create = true)
    } ?: throw DetailsSaveProblem.CantWrite(IllegalStateException("can't make the .komalilly folder"))

    private suspend fun readCopy(found: OfflineSeries, name: String): DetailsUndoCopy? {
        val folder = access.childFolder(found.url, LocalSidecars.FOLDER, create = false) ?: return null
        val file = access.list(folder).firstOrNull { !it.isDirectory && it.name == name } ?: return null
        return runCatching {
            LocalSidecars.json.decodeFromString<DetailsUndoCopy>(access.readBytes(file.key).decodeToString())
        }.getOrNull()?.takeIf { it.format == DetailsUndoCopy.FORMAT }
    }

    private fun writeCopy(folder: String, name: String, copy: DetailsUndoCopy) {
        val text = LocalSidecars.json.encodeToString(DetailsUndoCopy.serializer(), copy)
        access.writeFile(folder, name, text.encodeToByteArray())
    }

    /** File work on the IO threads; any failure is a [DetailsSaveProblem.CantWrite]. */
    private suspend fun <T> writeOrFail(block: suspend () -> T): T = try {
        withContext(io) { block() }
    } catch (e: Exception) {
        if (e is CancellationException || e is DetailsSaveProblem) throw e
        throw DetailsSaveProblem.CantWrite(e)
    }

    private fun OfflineSeriesMetadata.snapshot(): SeriesSidecarMetadata =
        toSidecar(everything = true).copy(locked = toSidecar().locked)

    private fun OfflineBook.toUndoBook() = UndoBook(
        key = url,
        size = sizeBytes,
        modified = localFileLastModified.epochSeconds,
        sha256 = fileHash.ifBlank { null },
    )

    private fun valueOf(snapshot: SeriesSidecarMetadata, field: String): JsonElement? =
        LocalSidecars.json.encodeToJsonElement(SeriesSidecarMetadata.serializer(), snapshot).jsonObject[field]

    companion object {
        const val UNDO_FILE = "find-details-undo.json"
        const val ORIGINAL_FILE = "find-details-original.json"
        private const val EARLIER_PREFIX = "before-"

        /** The sidecar names of the fields [request] sets. */
        fun fieldsOf(request: KomgaSeriesMetadataUpdateRequest): List<String> = listOfNotNull(
            "title".takeIf { request.title !is PatchValue.Unset },
            "summary".takeIf { request.summary !is PatchValue.Unset },
            "status".takeIf { request.status !is PatchValue.Unset },
            "readingDirection".takeIf { request.readingDirection !is PatchValue.Unset },
            "publisher".takeIf { request.publisher !is PatchValue.Unset },
            "genres".takeIf { request.genres !is PatchValue.Unset },
            "tags".takeIf { request.tags !is PatchValue.Unset },
            "totalBookCount".takeIf { request.totalBookCount !is PatchValue.Unset },
            "alternateTitles".takeIf { request.alternateTitles !is PatchValue.Unset },
            "links".takeIf { request.links !is PatchValue.Unset },
        )

        /** jpg, png or webp, by the image's first bytes (jpg when it can't be told). */
        fun imageExtension(bytes: ByteArray): String = when {
            bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
            bytes.size > 12 && bytes.decodeToString(8, 12) == "WEBP" -> "webp"
            else -> "jpg"
        }
    }
}

/** A request that puts each changed field back as it was, edited ("locked") or not. */
fun DetailsUndoCopy.restoreRequest(): KomgaSeriesMetadataUpdateRequest {
    val b = before
    val f = fields.toSet()
    fun lock(field: String) = if (field in f) PatchValue.Some(field in b.locked) else PatchValue.Unset
    fun <T> value(field: String, v: T?): PatchValue<T> = when {
        field !in f -> PatchValue.Unset
        v == null -> PatchValue.None
        else -> PatchValue.Some(v)
    }
    return KomgaSeriesMetadataUpdateRequest(
        title = value("title", b.title),
        titleLock = lock("title"),
        summary = value("summary", b.summary),
        summaryLock = lock("summary"),
        status = value("status", b.status?.let { s -> KomgaSeriesStatus.entries.firstOrNull { it.name == s } }),
        statusLock = lock("status"),
        readingDirection = value(
            "readingDirection",
            b.readingDirection?.let { d -> KomgaReadingDirection.entries.firstOrNull { it.name == d } },
        ),
        readingDirectionLock = lock("readingDirection"),
        publisher = value("publisher", b.publisher),
        publisherLock = lock("publisher"),
        genres = value("genres", b.genres.orEmpty()),
        genresLock = lock("genres"),
        tags = value("tags", b.tags.orEmpty()),
        tagsLock = lock("tags"),
        totalBookCount = value("totalBookCount", b.totalBookCount),
        totalBookCountLock = lock("totalBookCount"),
        alternateTitles = value(
            "alternateTitles", b.alternateTitles.orEmpty().map { KomgaAlternativeTitle(it.label, it.title) },
        ),
        alternateTitlesLock = lock("alternateTitles"),
        links = value("links", b.links.orEmpty().map { KomgaWebLink(it.label, it.url) }),
        linksLock = lock("links"),
    )
}

/**
 * The covers Find details keeps in a series' `.komalilly` folder: the series' `cover.jpg` (or `.png`, `.webp`), and
 * a book's `<book file>.cover.jpg` beside the book's own metadata file.
 */
object LocalCoverFile {
    private val extensions = listOf("jpg", "png", "webp")
    private val names = extensions.map { "cover.$it" }.toSet()
    fun isCover(name: String) = name in names

    /** The cover file of the book whose file is named [bookFile] ("Bone 01.cbz"), for an image of [extension]. */
    fun forBook(bookFile: String, extension: String) = "$bookFile.cover.$extension"

    /** Every name a cover of the book [bookFile] can have. */
    fun allForBook(bookFile: String) = extensions.map { forBook(bookFile, it) }
}
