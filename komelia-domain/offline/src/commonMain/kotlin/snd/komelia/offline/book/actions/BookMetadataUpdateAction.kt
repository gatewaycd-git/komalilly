// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.actions

import kotlinx.coroutines.flow.MutableSharedFlow
import snd.komelia.offline.action.OfflineAction
import snd.komelia.offline.book.repository.OfflineBookMetadataRepository
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.series.actions.SeriesAggregateBookMetadataAction
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.PatchValue
import snd.komga.client.sse.KomgaEvent
import kotlin.time.Clock

/**
 * fork: edits a book's details offline, as Komga does on the server: each field set, cleared or left as it is, and
 * each lock set as asked. Used for local libraries (whose edits are then written to their metadata files, which
 * follow the BookChanged event); upstream this was a stub.
 */
class BookMetadataUpdateAction(
    private val bookRepository: OfflineBookRepository,
    private val bookMetadataRepository: OfflineBookMetadataRepository,
    private val aggregateSeries: SeriesAggregateBookMetadataAction,
    private val komgaEvents: MutableSharedFlow<KomgaEvent>,
    private val clock: Clock = Clock.System,
) : OfflineAction {

    suspend fun run(bookId: KomgaBookId, request: KomgaBookMetadataUpdateRequest) {
        val book = bookRepository.get(bookId)
        val current = bookMetadataRepository.get(bookId)
        val updated = current.copy(
            title = request.title.or(current.title),
            titleLock = request.titleLock.or(current.titleLock),
            summary = request.summary.or(current.summary, cleared = ""),
            summaryLock = request.summaryLock.or(current.summaryLock),
            number = request.number.or(current.number),
            numberLock = request.numberLock.or(current.numberLock),
            numberSort = request.numberSort.or(current.numberSort),
            numberSortLock = request.numberSortLock.or(current.numberSortLock),
            releaseDate = request.releaseDate.orNullable(current.releaseDate),
            releaseDateLock = request.releaseDateLock.or(current.releaseDateLock),
            authors = request.authors.or(current.authors, cleared = emptyList()),
            authorsLock = request.authorsLock.or(current.authorsLock),
            tags = request.tags.or(current.tags, cleared = emptyList()),
            tagsLock = request.tagsLock.or(current.tagsLock),
            isbn = request.isbn.or(current.isbn, cleared = ""),
            isbnLock = request.isbnLock.or(current.isbnLock),
            links = request.links.or(current.links, cleared = emptyList()),
            linksLock = request.linksLock.or(current.linksLock),
            lastModified = clock.now(),
        )
        bookMetadataRepository.save(updated)
        aggregateSeries.execute(book.seriesId)
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
    }
}

/** The new value when one is given, [cleared] when the field is cleared, otherwise [current]. */
internal fun <T> PatchValue<T>.or(current: T, cleared: T = current): T = when (this) {
    is PatchValue.Some -> value
    PatchValue.None -> cleared
    PatchValue.Unset -> current
}

/** For a field that can be empty (no value): clearing it gives null. */
internal fun <T> PatchValue<T>.orNullable(current: T?): T? = when (this) {
    is PatchValue.Some -> value
    PatchValue.None -> null
    PatchValue.Unset -> current
}
