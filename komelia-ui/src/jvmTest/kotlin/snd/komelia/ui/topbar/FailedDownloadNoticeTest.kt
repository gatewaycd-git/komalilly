// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.vm.TestData
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals

/** The desktop's list of recent downloads. */
class FailedDownloadNoticeTest {
    private val book = TestData.komgaBook("b1")
    private val downloads = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 10)

    /** What the list has after a download under way and then [events], once it says [wanted], or after a while. */
    private fun shownAfter(vararg events: DownloadEvent, wanted: List<String>): List<String> = runBlocking {
        val state = NotificationsState(MutableSharedFlow(), downloads)
        downloads.subscriptionCount.first { it > 0 }
        downloads.emit(DownloadEvent.BookDownloadProgress(book, 100, 40))
        state.notifications.first { it.isNotEmpty() }
        for (event in events) downloads.emit(event)
        var last = emptyList<String>()
        withTimeoutOrNull(1500) {
            state.notifications.first { all ->
                last = all.map { it::class.simpleName.orEmpty() }
                last == wanted
            }
        }
        state.onDispose()
        last
    }

    @Test
    fun `a download that failed isn't shown as running`() {
        val shown = shownAfter(
            DownloadEvent.BookDownloadError(book.id, IllegalStateException("no")),
            wanted = listOf("BookDownloadFailed"),
        )
        assertEquals(listOf("BookDownloadFailed"), shown)
    }

    @Test
    fun `a download that was cancelled leaves the list`() {
        val shown = shownAfter(
            DownloadEvent.BookDownloadError(book.id, CancellationException("cancelled")),
            wanted = emptyList(),
        )
        assertEquals(emptyList(), shown)
    }

    @Test
    fun `a download that is tried again by itself is still running`() {
        val shown = shownAfter(
            DownloadEvent.BookDownloadError(book.id, IllegalStateException("no"), willRetry = true),
            wanted = listOf("BookDownloadProgress"),
        )
        assertEquals(listOf("BookDownloadProgress"), shown)
    }
}
