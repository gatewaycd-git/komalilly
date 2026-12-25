// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.issues

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_not_started
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_page_of
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_percent_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.issue_strip_read
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaReadListApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.pageReached
import snd.komelia.offline.opened.OpenedFiles
import snd.komelia.ui.BookSiblingsContext
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.MediaProfile
import snd.komga.client.common.KomgaPageRequest
import snd.komga.client.common.KomgaSort
import snd.komga.client.search.allOfBooks
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.issues.IssueList")

/** Read on elsewhere meanwhile, or new issues: asked for again when the controls are opened after this. */
private val UP_TO_DATE_FOR = 5.minutes

/**
 * fork (25 Dec, 1.1): the issues the reader can jump to: those of the open one's series, or of the read list it was
 * opened from, in that order. Without the server they are the downloaded ones, as in the app's other lists.
 */
class IssueList(
    private val bookApi: KomgaBookApi,
    private val readListApi: KomgaReadListApi,
    private val context: BookSiblingsContext,
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private val _issues = MutableStateFlow<List<KomeliaBook>>(emptyList())

    /** None when there is nothing to jump to. */
    val issues: StateFlow<List<KomeliaBook>> = _issues

    /** They couldn't be asked for; [open] tries again. */
    val failed = MutableStateFlow(false)

    private var loadedAt: TimeMark? = null
    private var loading: Job? = null

    /** The strip comes on screen while [current] is read. [neighbours]: known already, shown until the rest is. */
    fun open(current: KomeliaBook, neighbours: List<KomeliaBook> = emptyList()) {
        // a file opened from another app is a book by itself
        if (OpenedFiles.isOne(current.id)) return
        if (context == BookSiblingsContext.Series && current.oneshot) return

        val isListed = _issues.value.any { it.id == current.id }
        if (!isListed) {
            loadedAt = null
            _issues.value = neighbours.distinctBy { it.id }.takeIf { it.size > 1 }.orEmpty()
        }
        val isUpToDate = loadedAt?.let { it.elapsedNow() < UP_TO_DATE_FOR } ?: false
        if (isUpToDate || loading?.isActive == true) return
        loading = scope.launch { load(current) }
    }

    /** [open], for who can't watch [issues]. */
    suspend fun openAndWait(current: KomeliaBook) {
        open(current)
        loading?.join()
    }

    private suspend fun load(current: KomeliaBook) {
        try {
            val found = ask(current).filter { it.id == current.id || canBeOpened(it) }
            failed.value = false
            loadedAt = time.markNow()
            _issues.value = found.takeIf { it.size > 1 }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't load the other issues" }
            // those from before are still good to jump to
            failed.value = _issues.value.size < 2 || loadedAt == null
        }
    }

    private suspend fun ask(current: KomeliaBook): List<KomeliaBook> = when (context) {
        is BookSiblingsContext.ReadList ->
            readListApi.getBooksForReadList(context.id, pageRequest = KomgaPageRequest(unpaged = true)).content

        BookSiblingsContext.Series -> bookApi.getBookList(
            conditionBuilder = allOfBooks { seriesId { isEqualTo(current.seriesId) } },
            pageRequest = KomgaPageRequest(unpaged = true, sort = KomgaSort.KomgaBooksSort.byNumberAsc()),
        ).content
    }

    /** Its file is somewhere: on the server, or here. */
    private fun canBeOpened(book: KomeliaBook) = book.downloaded || !(book.deleted || book.remoteFileUnavailable)
}

/** How far an issue is read, for the strip. */
sealed interface IssuePlace {
    data object Now : IssuePlace
    data object Read : IssuePlace
    data object NotStarted : IssuePlace
    data class Page(val page: Int, val pages: Int) : IssuePlace

    /** A book of flowing text: its pages depend on the screen. */
    data class Percent(val percent: Int) : IssuePlace
}

/** What is written for a place, and what goes into it. */
internal class PlaceText(val text: StringResource, vararg val args: Any)

internal fun textFor(place: IssuePlace): PlaceText = when (place) {
    IssuePlace.Now -> PlaceText(Res.string.issue_strip_now)
    IssuePlace.Read -> PlaceText(Res.string.issue_strip_read)
    IssuePlace.NotStarted -> PlaceText(Res.string.home_not_started)
    is IssuePlace.Page -> PlaceText(Res.string.home_page_of, place.page, place.pages)
    is IssuePlace.Percent -> PlaceText(Res.string.home_percent_read, place.percent)
}

/** [turnedTo]: the page this reader is on in [book], newer than what the list says; null: not read here. */
fun placeIn(book: KomeliaBook, current: KomgaBookId, turnedTo: Int? = null): IssuePlace {
    val pages = book.media.pagesCount
    val page = turnedTo ?: book.pageReached
    val isRead = if (turnedTo == null) book.readProgress?.completed == true else pages > 0 && turnedTo >= pages
    return when {
        book.id == current -> IssuePlace.Now
        isRead -> IssuePlace.Read
        page == null || page < 1 || pages < 1 -> IssuePlace.NotStarted
        book.media.mediaProfile == MediaProfile.EPUB -> IssuePlace.Percent((page * 100 / pages).coerceIn(1, 99))
        else -> IssuePlace.Page(page, pages)
    }
}

/** The part of [book] that is read, 0 to 1. */
fun partRead(book: KomeliaBook, turnedTo: Int? = null): Float {
    val pages = book.media.pagesCount
    return when {
        turnedTo == null && book.readProgress?.completed == true -> 1f
        pages < 1 -> 0f
        else -> ((turnedTo ?: book.pageReached ?: 0) / pages.toFloat()).coerceIn(0f, 1f)
    }
}
