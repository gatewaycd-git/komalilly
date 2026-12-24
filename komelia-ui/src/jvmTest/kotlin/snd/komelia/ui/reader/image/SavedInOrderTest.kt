// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.ui.BookSiblingsContext
import snd.komelia.ui.fake
import snd.komelia.ui.reader.image.common.ReaderInTest
import snd.komelia.ui.suspending
import snd.komelia.ui.vm.TestData
import snd.komga.client.book.KomgaBookReadProgressUpdateRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow

/** Pages turned quicker than the server takes them: the place it ends up with is the last one. */
class SavedInOrderTest {
    @Test
    fun theLastPageTurnedToIsTheOneKept() = runBlocking {
        var onServer = 0
        val api = fake<KomgaBookApi> { method, args ->
            if (method.name.startsWith("markReadProgress")) suspending(args) {
                val page = (args[1] as KomgaBookReadProgressUpdateRequest).page!!
                delay(if (page == 3) 300 else 50) // one answer is slow in coming
                onServer = page
            } else null
        }
        ReaderInTest().use { test ->
            val reader = ReaderState(
                api, fake(), fake(), test.navigator, AppNotifications(), test.settings, MutableStateFlow(null), true,
                test.scope, BookSiblingsContext.Series, fake(), test.pageChanges,
            )
            reader.booksState.value = BookState(TestData.book("b"), test.pages(8), null, emptyList(), null, emptyList())
            val turns = listOf(3, 4, 5).map { page -> launch { reader.onProgressChange(page) } }
            turns.forEach { it.join() }
        }
        assertEquals(5, onServer)
    }
}
