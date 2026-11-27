// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.book.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.StateFlow
import snd.komelia.ui.dialogs.MetadataChecks
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komga.client.book.KomgaBookMetadataUpdateRequest
import snd.komga.client.common.KomgaAuthor
import snd.komga.client.common.KomgaWebLink
import snd.komga.client.common.patch
import snd.komga.client.common.patchLists

class BookEditMetadataState(
    val book: KomeliaBook,
    val allTags: StateFlow<List<String>>,
    private val bookApi: KomgaBookApi,
) {
    var title by mutableStateOf(book.metadata.title)

    var titleLock by mutableStateOf(book.metadata.titleLock)
    var summary by mutableStateOf(book.metadata.summary)
    var summaryLock by mutableStateOf(book.metadata.summaryLock)
    var number by mutableStateOf(book.metadata.number)
    var numberLock by mutableStateOf(book.metadata.numberLock)
    // fork: kept as typed, so an empty or unreadable sort number shows as a problem instead of being ignored
    var numberSortText by mutableStateOf(book.metadata.numberSort.toString().removeSuffix(".0"))
    var numberSortLock by mutableStateOf(book.metadata.numberSortLock)
    // fork: chosen in a calendar, so it's always a real date (typed text could be anything)
    var releaseDate by mutableStateOf(book.metadata.releaseDate)
    var releaseDateLock by mutableStateOf(book.metadata.releaseDateLock)
    var authorsLock by mutableStateOf(book.metadata.authorsLock)
    var tags by mutableStateOf(book.metadata.tags)
    var tagsLock by mutableStateOf(book.metadata.tagsLock)
    var isbn by mutableStateOf(book.metadata.isbn)
    var isbnLock by mutableStateOf(book.metadata.isbnLock)
    var links = mutableStateListOf<KomgaWebLink>()
        .also { it.addAll(book.metadata.links) }
    var linksLock by mutableStateOf(book.metadata.linksLock)

    private val defaultRoles =
        listOf(
            "writer",
            "penciller",
            "inker",
            "colorist",
            "letterer",
            "cover",
            "editor",
            "translator"
        )

    var authors by mutableStateOf(
        defaultRoles.associateWith { emptyList<KomgaAuthor>() }
            .plus(book.metadata.authors.groupBy { it.role })
    )

    /** fork: every field is acceptable (the dialog's Save stays off until it is). */
    val isValid: Boolean
        get() = MetadataChecks.needed(title) == null &&
            MetadataChecks.needed(number) == null &&
            MetadataChecks.sortNumber(numberSortText) == null &&
            MetadataChecks.isbn(isbn) == null &&
            MetadataChecks.linksOk(links) &&
            authors.values.flatten().all { it.name.isNotBlank() }

    suspend fun saveMetadataChanges() {
        val bookMetadata = book.metadata
        val newAuthors = authors.flatMap { (_, authorsForRole) -> authorsForRole }
        val newReleaseDate = releaseDate
        val numberSort = numberSortText.trim().toFloatOrNull() ?: bookMetadata.numberSort
        val request = KomgaBookMetadataUpdateRequest(
            title = patch(bookMetadata.title, title),
            titleLock = patch(bookMetadata.titleLock, titleLock),
            summary = patch(bookMetadata.summary, summary),
            summaryLock = patch(bookMetadata.summaryLock, summaryLock),
            number = patch(bookMetadata.number, number),
            numberLock = patch(bookMetadata.numberLock, numberLock),
            numberSort = patch(bookMetadata.numberSort, numberSort),
            numberSortLock = patch(bookMetadata.numberSortLock, numberSortLock),
            releaseDate = patch(bookMetadata.releaseDate, newReleaseDate),
            releaseDateLock = patch(bookMetadata.releaseDateLock, releaseDateLock),
            authors = patchLists(bookMetadata.authors, newAuthors),
            authorsLock = patch(bookMetadata.authorsLock, authorsLock),
            tags = patchLists(bookMetadata.tags, tags),
            tagsLock = patch(bookMetadata.tagsLock, tagsLock),
            isbn = patch(bookMetadata.isbn, isbn),
            isbnLock = patch(bookMetadata.isbnLock, isbnLock),
            links = patchLists(bookMetadata.links, links),
            linksLock = patch(bookMetadata.linksLock, linksLock),
        )

        bookApi.updateMetadata(book.id, request)
    }

}
