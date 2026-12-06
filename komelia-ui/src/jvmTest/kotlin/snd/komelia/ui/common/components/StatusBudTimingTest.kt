// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.ui.heartbeat.ServerIssue
import snd.komelia.ui.heartbeat.ServerMark
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * When the bud opens out and folds away (the user's design, 5 Dec): a moment after a new page is put up, and only
 * once nothing has been going on for a while, keeping what it said while it folds.
 */
@OptIn(ExperimentalTestApi::class)
class StatusBudTimingTest {
    // decided, so nothing breathes: the clock only moves when the test moves it
    private val down = ServerMark("http://heather:25600", "Heather", 0xFFCF9CBE, ServerIssue.UNREACHABLE)
    private val marks = MutableStateFlow(emptyList<ServerMark>())
    private val status = BudStatus(
        marks = marks,
        showingDownloads = MutableStateFlow(false),
        canGoOffline = MutableStateFlow(false),
        tryNow = {},
        signIn = {},
        goOffline = {},
    )

    /** How many buds with marks are on screen (none, or one opening, there or folding). */
    private fun ComposeUiTest.budsWithMarks() =
        onAllNodesWithContentDescription("What's happening with the servers", useUnmergedTree = true)
            .fetchSemanticsNodes().size

    private fun ComposeUiTest.after(millis: Long) {
        mainClock.advanceTimeBy(millis)
        waitForIdle()
    }

    private fun ComposeUiTest.showBud() {
        mainClock.autoAdvance = false
        setContent { StatusBud(status = status) }
    }

    @Test
    fun `on a new page it opens only once the page has settled`() = runComposeUiTest {
        marks.value = listOf(down)
        showBud()
        after(300)
        assertEquals(0, budsWithMarks(), "not yet, while the page fades in")
        after(400)
        assertEquals(1, budsWithMarks())
    }

    @Test
    fun `it holds a moment before folding away, still saying what it said`() = runComposeUiTest {
        marks.value = listOf(down)
        showBud()
        after(1000)
        marks.value = emptyList()
        after(1200)
        assertEquals(1, budsWithMarks(), "held, with its marks, not a bare bud")
        after(1500)
        assertEquals(0, budsWithMarks(), "folded away")
    }

    @Test
    fun `a server back for an instant doesn't make it fold and open again`() = runComposeUiTest {
        marks.value = listOf(down)
        showBud()
        after(1000)
        marks.value = emptyList()
        after(500)
        assertEquals(1, budsWithMarks(), "still there while the server is back")
        marks.value = listOf(down)
        // checked often: it must never have gone in between
        repeat(20) {
            after(100)
            assertEquals(1, budsWithMarks())
        }
    }

    @Test
    fun `once the page has settled, trouble later shows without the wait`() = runComposeUiTest {
        showBud()
        // a page with nothing to say has settled once the fold-away wait has passed
        after(2000)
        assertEquals(0, budsWithMarks(), "nothing to say: no bud")
        marks.value = listOf(down)
        after(100)
        assertEquals(1, budsWithMarks(), "the page has settled: it opens straight away")
    }
}
