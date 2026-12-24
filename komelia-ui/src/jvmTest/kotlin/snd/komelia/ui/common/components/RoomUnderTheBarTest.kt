// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.ui.LocalBookDownloadEvents
import snd.komelia.ui.LocalKomgaEvents
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.common.itemlist.BookLazyCardGrid
import snd.komelia.ui.common.menus.bulk.BulkActionsPanelHeight
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass
import snd.komelia.ui.vm.TestData
import kotlin.test.Test
import kotlin.test.assertTrue

/** A read list on a phone held sideways, with books chosen: the bar for them lies over the end of the list. */
class RoomUnderTheBarTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the last book's title can be brought above the bar`() = runDesktopComposeUiTest(900, 360) {
        val books = (1..12).map { TestData.book("Book $it", number = it.toFloat()) }
        var chosen by mutableStateOf(emptyList<KomeliaBook>())
        val grid = LazyGridState()
        setContent {
            CompositionLocalProvider(
                LocalBookDownloadEvents provides null,
                LocalKomgaEvents provides MutableSharedFlow(),
                LocalLibraries provides MutableStateFlow(emptyList()),
                LocalOfflineMode provides MutableStateFlow(false),
                LocalPlatform provides PlatformType.MOBILE,
                LocalWindowWidth provides WindowSizeClass.MEDIUM,
            ) {
                BookLazyCardGrid(
                    books, onBookClick = {}, onBookReadClick = null, bookMenuActions = null,
                    selectedBooks = chosen, onBookSelect = {},
                    totalPages = 1, currentPage = 1, onPageChange = {}, gridState = grid,
                )
            }
        }
        chosen = books.take(1)
        waitForIdle()
        runBlocking { grid.scrollToItem(books.size) }
        waitForIdle()
        val title = onNodeWithText("Book 12").fetchSemanticsNode().boundsInWindow
        assertTrue(title.bottom <= 360 - BulkActionsPanelHeight.value, "$title")
    }
}
