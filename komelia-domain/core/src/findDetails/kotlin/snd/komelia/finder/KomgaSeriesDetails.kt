// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.local.CoverUndo
import snd.komelia.offline.local.DetailsSaveProblem
import snd.komelia.offline.local.DetailsSaver
import snd.komelia.offline.local.DetailsUndoCopy
import snd.komelia.offline.local.LocalSeriesDetails
import snd.komelia.offline.local.SeriesSidecarMetadata
import snd.komelia.offline.local.SidecarAlternateTitle
import snd.komelia.offline.local.SidecarLink
import snd.komelia.offline.local.UndoBook
import snd.komelia.offline.local.UndoCheck
import snd.komelia.offline.local.restoreRequest
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaThumbnailId
import snd.komga.client.common.PatchValue
import snd.komga.client.search.allOfBooks
import snd.komga.client.series.KomgaSeriesId
import snd.komga.client.series.KomgaSeriesMetadata
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest
import kotlin.time.Clock

private val logger = KotlinLogging.logger("snd.komelia.finder.KomgaSeriesDetails")

/**
 * Saves found details on a Komga series (admins only), with undo and restore. Komga has no folder next to the books
 * for the copies, so they're kept on this device ([copies]), per server: the old values only. Covers stay in Komga's
 * own list, so undo just selects the old one again and removes the uploaded one.
 *
 * The order keeps every failure safe:
 * 1. the series is read fresh: changed by someone else since the comparison, nothing is written;
 * 2. the undo copy is kept on the device;
 * 3. the cover is uploaded, then the ticked fields are written, each locked so a Komga refresh doesn't undo them.
 * If 3 fails, what was done is put back; if even that fails (the server stopped answering), the undo copy stays and
 * the save is reported as partly done, so Undo can put it right later.
 */
class KomgaSeriesDetails(
    private val seriesApi: KomgaSeriesApi,
    private val bookApi: KomgaBookApi,
    private val copies: FindDetailsCopiesRepository,
    private val server: suspend () -> String,
    private val clock: Clock = Clock.System,
) : DetailsSaver {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    override suspend fun undoCopy(seriesId: KomgaSeriesId): DetailsUndoCopy? = read(seriesId, UNDO)
    override suspend fun originalCopy(seriesId: KomgaSeriesId): DetailsUndoCopy? = read(seriesId, ORIGINAL)

    override suspend fun save(
        seriesId: KomgaSeriesId,
        request: KomgaSeriesMetadataUpdateRequest,
        cover: ByteArray?,
        source: String,
        sourceUrl: String?,
        seen: KomgaSeriesMetadata?,
    ) = mutex.withLock {
        // 1. as it is on the server now
        val fresh = onServer { seriesApi.getOneSeries(seriesId) }
        if (seen != null && seen != fresh.metadata) throw DetailsSaveProblem.ChangedOnServer()
        val previousCover = onServer { seriesApi.getThumbnails(seriesId) }.firstOrNull { it.selected }?.id?.value

        // 2. the undo copy
        val originalBefore = read(seriesId, ORIGINAL)
        var undo = DetailsUndoCopy(
            savedAt = clock.now().toString(),
            source = source,
            sourceUrl = sourceUrl,
            fields = LocalSeriesDetails.fieldsOf(request),
            before = fresh.metadata.snapshot(),
            cover = cover?.let { CoverUndo(file = "", previousThumbnailId = previousCover) },
            books = books(seriesId),
            first = originalBefore == null,
        )
        write(seriesId, UNDO, undo)

        // 3. the cover, then the fields
        try {
            if (cover != null) {
                val name = "cover." + LocalSeriesDetails.imageExtension(cover)
                val added = onServer { seriesApi.uploadThumbnail(seriesId, cover, name, selected = true) }
                undo = undo.copy(cover = undo.cover?.copy(newThumbnailId = added.id.value))
                write(seriesId, UNDO, undo)
            }
            if (undo.fields.isNotEmpty()) onServer { seriesApi.update(seriesId, request.lockingWhatItSets()) }
            undo = undo.copy(after = onServer { seriesApi.getOneSeries(seriesId) }.metadata.snapshot())
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logger.warn { "Find details: saving to Komga failed (${e::class.simpleName}), putting the series back" }
            val putBack = runCatching { putBack(seriesId, undo) }
            if (putBack.isFailure) {
                // the server stopped answering: keep the undo copy, so Undo can put it right later
                throw DetailsSaveProblem.PartlySaved()
            }
            delete(seriesId, UNDO)
            throw e as? DetailsSaveProblem ?: DetailsSaveProblem.ServerUnreachable()
        }
        write(seriesId, ORIGINAL, originalAfter(originalBefore, undo))
        write(seriesId, UNDO, undo)
    }

    override suspend fun checkUndo(seriesId: KomgaSeriesId): UndoCheck {
        val undo = read(seriesId, UNDO) ?: throw DetailsSaveProblem.NothingToUndo()
        val now = onServer { seriesApi.getOneSeries(seriesId) }.metadata.snapshot()
        val changedFields = undo.after?.let { after -> undo.fields.filter { valueOf(now, it) != valueOf(after, it) } }
            .orEmpty()
        val saved = undo.books.associateBy { it.key }
        val changedBooks = books(seriesId).count { book ->
            val before = saved[book.key] ?: return@count false
            before.sha256 != null && book.sha256 != null && before.sha256 != book.sha256
        }
        return UndoCheck(changedFields, changedBooks)
    }

    override suspend fun undo(seriesId: KomgaSeriesId) = mutex.withLock {
        val undo = read(seriesId, UNDO) ?: throw DetailsSaveProblem.NothingToUndo()
        putBack(seriesId, undo)
        delete(seriesId, UNDO)
        // the first save undone: the series is as it was before Find details
        if (undo.first) delete(seriesId, ORIGINAL)
    }

    override suspend fun restoreOriginal(seriesId: KomgaSeriesId) = mutex.withLock {
        val original = read(seriesId, ORIGINAL) ?: throw DetailsSaveProblem.NothingToUndo()
        if (original.fields.isNotEmpty()) onServer { seriesApi.update(seriesId, original.restoreRequest()) }
        val thumbnails = onServer { seriesApi.getThumbnails(seriesId) }
        original.cover?.previousThumbnailId?.let { id ->
            if (thumbnails.any { it.id.value == id }) {
                onServer { seriesApi.selectThumbnail(seriesId, KomgaThumbnailId(id)) }
            }
        }
        thumbnails.filter { it.id.value in original.addedCoverIds }
            .forEach { onServer { seriesApi.deleteThumbnail(seriesId, it.id) } }
        delete(seriesId, UNDO)
        delete(seriesId, ORIGINAL)
    }

    /**
     * The undo copy's fields put back (with their locks as they were) and the old cover selected again. Only what
     * differs on the server is written: after a failed save the fields may never have been changed.
     */
    private suspend fun putBack(seriesId: KomgaSeriesId, undo: DetailsUndoCopy) {
        val now = onServer { seriesApi.getOneSeries(seriesId) }.metadata.snapshot()
        val fieldsDiffer = undo.fields.any { field ->
            valueOf(now, field) != valueOf(undo.before, field) ||
                (field in now.locked) != (field in undo.before.locked)
        }
        if (fieldsDiffer) onServer { seriesApi.update(seriesId, undo.restoreRequest()) }
        val cover = undo.cover ?: return
        cover.previousThumbnailId?.let { onServer { seriesApi.selectThumbnail(seriesId, KomgaThumbnailId(it)) } }
        cover.newThumbnailId?.let { onServer { seriesApi.deleteThumbnail(seriesId, KomgaThumbnailId(it)) } }
    }

    /** The original copy after a save: a new one from the first save, or the old one told what this save changed. */
    private fun originalAfter(old: DetailsUndoCopy?, save: DetailsUndoCopy): DetailsUndoCopy {
        val added = listOfNotNull(save.cover?.newThumbnailId)
        return old?.copy(
            fields = (old.fields + save.fields).distinct(),
            addedCoverIds = (old.addedCoverIds + added).distinct(),
            cover = old.cover ?: save.cover?.copy(newThumbnailId = null),
        ) ?: save.copy(after = null, first = true, addedCoverIds = added)
    }

    /** The series' books and Komga's own file hashes (when that library hashes files). */
    private suspend fun books(seriesId: KomgaSeriesId): List<UndoBook> = runCatching {
        bookApi.getBookList(
            allOfBooks { seriesId { isEqualTo(seriesId) } },
            pageRequest = KomgaPageRequest(size = MAX_BOOKS),
        ).content.map { UndoBook(it.id.value, it.sizeBytes, 0, it.fileHash.ifBlank { null }) }
    }.getOrElse { e ->
        if (e is CancellationException) throw e
        emptyList()
    }

    /**
     * A Komga call: no answer is [DetailsSaveProblem.ServerUnreachable]; 401/403 [DetailsSaveProblem.NotAllowed]; any
     * other error answer [DetailsSaveProblem.Refused], logged with what Komga said so it can be looked into.
     */
    private suspend fun <T> onServer(call: suspend () -> T): T = try {
        call()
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
        logger.info { "Find details: Komga call failed: ${e::class.simpleName}" }
        throw DetailsSaveProblem.ServerUnreachable()
    }

    private suspend fun read(seriesId: KomgaSeriesId, kind: String): DetailsUndoCopy? {
        val text = copies.get(server(), seriesId.value, kind) ?: return null
        return runCatching { json.decodeFromString<DetailsUndoCopy>(text) }.getOrNull()
    }

    private suspend fun write(seriesId: KomgaSeriesId, kind: String, copy: DetailsUndoCopy) =
        copies.put(server(), seriesId.value, kind, json.encodeToString(DetailsUndoCopy.serializer(), copy))

    private suspend fun delete(seriesId: KomgaSeriesId, kind: String) = copies.delete(server(), seriesId.value, kind)

    private fun valueOf(snapshot: SeriesSidecarMetadata, field: String) =
        json.encodeToJsonElement(SeriesSidecarMetadata.serializer(), snapshot).jsonObject[field]

    private companion object {
        const val UNDO = "undo"
        const val ORIGINAL = "original"
        const val MAX_BOOKS = 1000
        const val MAX_LOGGED_ANSWER = 500
    }
}

/** Every field the edit sets is locked too, as Komga's own web app does, so a Komga refresh doesn't replace it. */
fun KomgaSeriesMetadataUpdateRequest.lockingWhatItSets(): KomgaSeriesMetadataUpdateRequest {
    fun lock(value: PatchValue<*>, current: PatchValue<Boolean>) =
        if (value is PatchValue.Unset) current else PatchValue.Some(true)
    return copy(
        titleLock = lock(title, titleLock),
        summaryLock = lock(summary, summaryLock),
        statusLock = lock(status, statusLock),
        readingDirectionLock = lock(readingDirection, readingDirectionLock),
        publisherLock = lock(publisher, publisherLock),
        genresLock = lock(genres, genresLock),
        tagsLock = lock(tags, tagsLock),
        totalBookCountLock = lock(totalBookCount, totalBookCountLock),
        alternateTitlesLock = lock(alternateTitles, alternateTitlesLock),
        linksLock = lock(links, linksLock),
    )
}

/** Every field of a Komga series as it is, with which are locked: the same form as a local series' copy. */
fun KomgaSeriesMetadata.snapshot(): SeriesSidecarMetadata {
    val locks = listOf(
        "title" to titleLock, "titleSort" to titleSortLock, "summary" to summaryLock, "status" to statusLock,
        "readingDirection" to readingDirectionLock, "publisher" to publisherLock, "ageRating" to ageRatingLock,
        "language" to languageLock, "genres" to genresLock, "tags" to tagsLock,
        "totalBookCount" to totalBookCountLock, "alternateTitles" to alternateTitlesLock, "links" to linksLock,
    ).filter { it.second }.map { it.first }
    return SeriesSidecarMetadata(
        title = title,
        titleSort = titleSort,
        summary = summary,
        status = status.name,
        readingDirection = readingDirection?.name,
        publisher = publisher,
        ageRating = ageRating,
        language = language,
        genres = genres.sorted(),
        tags = tags.sorted(),
        totalBookCount = totalBookCount,
        alternateTitles = alternateTitles.map { SidecarAlternateTitle(it.label, it.title) },
        links = links.map { SidecarLink(it.label, it.url) },
        locked = locks,
    )
}
