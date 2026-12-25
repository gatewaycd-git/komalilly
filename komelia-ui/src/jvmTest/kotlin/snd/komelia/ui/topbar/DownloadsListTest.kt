// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.ui.vm.TestData
import kotlin.test.Test
import kotlin.test.assertEquals

/** The desktop's list of recent downloads: how it is closed again. (Escape is the window's own work, as for menus.) */
@OptIn(ExperimentalTestApi::class)
class DownloadsListTest {
    private val book = TestData.komgaBook("b1")

    private fun ComposeUiTest.click(tag: String, x: Float = 20f, y: Float = 20f) {
        onNodeWithTag(tag).performMouseInput { click(Offset(x, y)) }
        waitForIdle()
    }

    /** In the lowest window the app can have. */
    private fun withTheListOpen(check: ComposeUiTest.(NotificationsState) -> Unit) = runDesktopComposeUiTest(800, 500) {
        val downloads = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 10)
        val state = NotificationsState(MutableSharedFlow(), downloads)
        runBlocking {
            downloads.subscriptionCount.first { it > 0 }
            downloads.emit(DownloadEvent.BookDownloadCompleted(book))
            state.notifications.first { it.isNotEmpty() }
        }
        setContent {
            Box(Modifier.fillMaxSize().testTag("window")) { DownloadsPopupIcon(state, Modifier.testTag("button")) }
        }
        waitForIdle()
        onNodeWithTag("button").performClick()
        onNodeWithText(book.metadata.title).assertIsDisplayed()
        check(state)
        state.onDispose()
    }

    @Test
    fun `its own button closes it, and opens it again`() = withTheListOpen { state ->
        click("button")
        onNodeWithText(book.metadata.title).assertDoesNotExist()
        click("button")
        assertEquals(true, state.notificationsOpen.value)
    }

    @Test
    fun `a click just below a short list closes it`() = withTheListOpen { state ->
        click("window", x = 100f, y = 300f)
        assertEquals(false, state.notificationsOpen.value)
    }
}
