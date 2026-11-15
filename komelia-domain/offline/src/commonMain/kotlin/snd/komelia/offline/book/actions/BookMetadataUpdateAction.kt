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
            titleLock = lockFor(request.title, current.title, request.titleLock, current.titleLock),
            summary = request.summary.or(current.summary, cleared = ""),
            summaryLock = lockFor(request.summary, current.summary, request.summaryLock, current.summaryLock),
            number = request.number.or(current.number),
            numberLock = lockFor(request.number, current.number, request.numberLock, current.numberLock),
            numberSort = request.numberSort.or(current.numberSort),
            numberSortLock =
                lockFor(request.numberSort, current.numberSort, request.numberSortLock, current.numberSortLock),
            releaseDate = request.releaseDate.orNullable(current.releaseDate),
            releaseDateLock =
                lockFor(request.releaseDate, current.releaseDate, request.releaseDateLock, current.releaseDateLock),
            authors = request.authors.or(current.authors, cleared = emptyList()),
            authorsLock = lockFor(request.authors, current.authors, request.authorsLock, current.authorsLock),
            tags = request.tags.or(current.tags, cleared = emptyList()),
            tagsLock = lockFor(request.tags, current.tags, request.tagsLock, current.tagsLock),
            isbn = request.isbn.or(current.isbn, cleared = ""),
            isbnLock = lockFor(request.isbn, current.isbn, request.isbnLock, current.isbnLock),
            links = request.links.or(current.links, cleared = emptyList()),
            linksLock = lockFor(request.links, current.links, request.linksLock, current.linksLock),
            lastModified = clock.now(),
        )
        bookMetadataRepository.save(updated)
        aggregateSeries.execute(book.seriesId)
        komgaEvents.emit(KomgaEvent.BookChanged(book.id, book.seriesId, book.libraryId))
    }
}

/**
 * A field the edit changes gets locked, as Komga's own web app does when you edit a field (the Edit dialog only sends
 * a lock when its padlock is tapped, which still wins). Locked fields are what local libraries keep in their
 * metadata files, so an unlocked edit would be lost on the next reinstall.
 */
internal fun <T> lockFor(value: PatchValue<T>, currentValue: T, lock: PatchValue<Boolean>, current: Boolean): Boolean =
    when {
        lock is PatchValue.Some -> lock.value
        value.changes(currentValue) -> true
        else -> current
    }

/** Whether applying this patch changes [current] (the dialog also sends lists that stay the same). */
private fun <T> PatchValue<T>.changes(current: T): Boolean = when (this) {
    // compare lists by their items: the dialog sends Compose state lists, which don't equal plain lists
    is PatchValue.Some -> {
        val new: Any? = value
        if (new is List<*> && current is List<*>) new.toList() != current.toList() else new != current
    }
    PatchValue.None -> current != null && current != "" && current != emptyList<Any>()
    PatchValue.Unset -> false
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
