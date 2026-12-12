// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_book_file_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_book_file_replaced
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode.Companion.NotFound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.reader.image.fileVersion
import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.KomgaMediaStatus
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.sse.KomgaEvent

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.OpenBookWatch")

/** [book], as it is now: its file is another one than the reader opened, or ([isBack]) was gone and is there again. */
class OpenBookChange(val book: KomeliaBook, val isBack: Boolean)

/**
 * fork (12 Dec): keeps up with the file of the book being read, and of the ones before and after it. A replaced file
 * gets its pages asked for again; a file that is gone is said once, and the pages already here can still be read.
 * (The reader heard of neither: it went on with the old file's pages, and every page turn in a book Komga no longer
 * had put up an error.)
 */
class OpenBookWatch(
    private val bookApi: KomgaBookApi,
    private val events: Flow<KomgaEvent>,
    private val notifications: AppNotifications,
    private val current: () -> KomeliaBook?,
    private val neighbours: () -> List<KomeliaBook> = { emptyList() },
    /** A library added from the device: a book "deleted" there is a file that is gone, not a copy kept here. */
    private val isLocalLibrary: suspend (KomgaLibraryId) -> Boolean = { false },
    /** Shows the new file; false when it can't be shown yet. */
    private val onChange: suspend (OpenBookChange) -> Boolean,
    private val say: suspend (StringResource) -> Unit = { notifications.add(AppNotification.Normal(getString(it))) },
) {
    private var gone: KomgaBookId? = null

    fun start(scope: CoroutineScope): Job = events
        .filterIsInstance<KomgaEvent.BookEvent>()
        .onEach { event -> onEvent(event.bookId) }
        .launchIn(scope)

    /** Something about [id] changed: its file, or only its details or reading place. */
    private suspend fun onEvent(id: KomgaBookId) {
        val known = (listOfNotNull(current()) + neighbours()).firstOrNull { it.id == id } ?: return
        try {
            look(known)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClientRequestException) {
            if (e.response.status == NotFound) onGone(known)
            else logger.warn(e) { "Can't look at the changed book $id" }
        } catch (e: Exception) {
            // the server is away just now, say: the book on screen stays as it is
            logger.warn(e) { "Can't look at the changed book $id" }
        }
    }

    private suspend fun look(known: KomeliaBook) {
        val id = known.id
        val isLocalCopy = bookApi.isContentLocal(id)
        val now = bookApi.getOne(id)
        if (now.deleted && (!isLocalCopy || isLocalLibrary(now.libraryId))) return onGone(known)
        // Komga, still reading a replaced file, has no pages to give; it tells again when it is done
        if (now.media.status != KomgaMediaStatus.READY) return
        val isBack = gone == id
        if (isBack) gone = null
        // a book's file can be replaced while the reader reads the downloaded copy: that one is still the old one
        val isReplaced = now.fileVersion(isLocalCopy) != known.fileVersion(isLocalCopy)
        if (!isReplaced && !isBack) return
        val isShown = onChange(OpenBookChange(now, isBack))
        if (isShown && isReplaced && current()?.id == id) say(Res.string.reader_book_file_replaced)
    }

    /** Runs [save], the reading place of [book]; that Komga no longer has the book is said once. */
    suspend fun unlessGone(book: KomeliaBook, save: suspend () -> Unit) {
        try {
            save()
        } catch (e: ClientRequestException) {
            if (e.response.status != NotFound) throw e
            onGone(book)
        }
    }

    private suspend fun onGone(book: KomeliaBook) {
        if (gone == book.id || current()?.id != book.id) return
        gone = book.id
        say(Res.string.reader_book_file_gone)
    }
}
