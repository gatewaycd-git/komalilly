// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.ui.heartbeat.ServerIssue
import snd.komelia.ui.heartbeat.ServerMark
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * When the bud's marks open out and fold away (the user's design, 5 Dec): a moment after a new page is put up, and
 * only once nothing has been going on for a while, keeping what they said while they fold. The bud's button itself is
 * always there, and with nothing wrong its card says so (the user, 10 Dec).
 */
@OptIn(ExperimentalTestApi::class)
class StatusBudTimingTest {
    // the clock only moves when the test moves it (a problem makes the bud breathe without end)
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
        onAllNodesWithTag(BUD_TROUBLE_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

    /** How many bud buttons are on screen: always one, marks or not (the user, 10 Dec). */
    private fun ComposeUiTest.buds() =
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
        assertEquals(1, buds(), "the button stays")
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
        assertEquals(0, budsWithMarks(), "nothing to say: no marks")
        assertEquals(1, buds(), "but the button is there")
        marks.value = listOf(down)
        after(100)
        assertEquals(1, budsWithMarks(), "the page has settled: it opens straight away")
    }

    @Test
    fun `a server asked again only breathes until the wait has lasted`() = runComposeUiTest {
        val retrying = down.copy(issue = ServerIssue.RETRYING)
        showBud()
        after(2000)
        marks.value = listOf(retrying)
        after(RETRY_GRACE_MILLIS - 1000)
        assertEquals(0, budsWithMarks(), "a phone just unlocked: no colour yet, only breathing")
        after(1500)
        assertEquals(1, budsWithMarks(), "it lasted: the ring takes the server's colour")
    }

    @Test
    fun `during a short miss the card says the server is being asked again`() = runComposeUiTest {
        showBud()
        after(2000)
        marks.value = listOf(down.copy(issue = ServerIssue.RETRYING))
        after(5000)
        assertEquals(0, budsWithMarks(), "the ring stays calm")
        onNodeWithContentDescription("What's happening with the servers").performClick()
        after(500)
        onNodeWithTag(BUD_ALL_WELL_TAG).assertDoesNotExist()
        onNodeWithText("Heather didn't answer · asking again").assertExists()
    }

    @Test
    fun `after Try again a server still down is named once more, one that is back isn't`() = runComposeUiTest {
        marks.value = listOf(down)
        showBud()
        after(2000)
        fun tryAgain() {
            onNodeWithContentDescription("What's happening with the servers").performClick()
            after(500)
            onNodeWithText("Try again").performClick()
        }
        tryAgain()
        after(ASKING_AGAIN_MILLIS / 2)
        assertEquals(emptyList(), status.message, "not before the server has had time to answer")
        after(ASKING_AGAIN_MILLIS)
        assertEquals(listOf(down), status.message)

        status.message = emptyList()
        tryAgain()
        marks.value = emptyList()
        after(ASKING_AGAIN_MILLIS + 500)
        assertEquals(emptyList(), status.message)
    }

    @Test
    fun `a short miss never colours the ring`() = runComposeUiTest {
        val retrying = down.copy(issue = ServerIssue.RETRYING)
        showBud()
        after(2000)
        marks.value = listOf(retrying)
        after(5000)
        marks.value = emptyList()
        repeat(15) {
            after(1000)
            assertEquals(0, budsWithMarks())
        }
    }

    @Test
    fun `with nothing wrong the bud's card says all is well`() = runComposeUiTest {
        showBud()
        after(2000)
        onNodeWithContentDescription("What's happening with the servers").performClick()
        after(500)
        onNodeWithTag(BUD_ALL_WELL_TAG).assertExists()
    }

    @Test
    fun `offline with a server to go back to, the card offers Go online`() = runComposeUiTest {
        var wentOnline = false
        val offlineStatus = BudStatus(
            marks = marks,
            showingDownloads = MutableStateFlow(false),
            canGoOffline = MutableStateFlow(false),
            tryNow = {},
            signIn = {},
            goOffline = {},
            offline = MutableStateFlow(true),
            canGoOnline = MutableStateFlow(true),
            goOnline = { wentOnline = true },
        )
        mainClock.autoAdvance = false
        setContent { StatusBud(status = offlineStatus) }
        after(2000)
        onNodeWithContentDescription("What's happening with the servers").performClick()
        after(500)
        onNodeWithText("Offline · showing your downloads").assertExists()
        onNodeWithText("Go online").performClick()
        assertEquals(true, wentOnline)
    }
}
