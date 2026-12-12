// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.heartbeat

import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.offline.server.model.OfflineMediaServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bud's marks: whose server, and what's going on with it. */
class ServerMarksTest {
    private val heather = OfflineMediaServer(url = "http://heather:25600", name = "Heather", colour = 0xFFCF9CBE)
    private val mint = OfflineMediaServer(url = "http://mint:25600", name = "Mint", colour = 0xFF8FCBB2)
    private val iris = OfflineMediaServer(url = "http://iris:25600", name = "Iris")
    private val saved = listOf(heather, mint, iris)

    private fun marks(
        shown: HeartbeatState? = HeartbeatState(),
        others: Map<String, Trouble> = emptyMap(),
        offline: Boolean = false,
    ) = serverMarks(heather.url, shown, others, saved, offline)

    @Test
    fun allWellHasNoMarks() {
        assertEquals(emptyList(), marks())
    }

    @Test
    fun theShownServerRetryingIsUndecided() {
        val mark = marks(HeartbeatState(reconnecting = true)).single()
        assertEquals(ServerIssue.RETRYING, mark.issue)
        assertEquals("Heather", mark.name)
        assertEquals(0xFFCF9CBE, mark.colour)
        assertTrue(mark.shown)
        assertTrue(!mark.decided)
    }

    @Test
    fun anotherServerThatMissedOneAnswerIsUndecidedToo() {
        val marks = serverMarks(
            heather.url, HeartbeatState(), mapOf(iris.url to Trouble.NOT_ANSWERING), saved, false,
            unsureOthers = setOf(iris.url, mint.url),
        )
        val expected = listOf("Iris" to ServerIssue.RETRYING, "Mint" to ServerIssue.RETRYING)
        assertEquals(expected, marks.map { it.name to it.issue })
        assertEquals(emptyList(), newlyUnreachable(emptyList(), marks), "no message rises for it yet")
    }

    @Test
    fun theShownServerDownIsDecided() {
        val mark = marks(HeartbeatState(serverDown = true, serverUnreachable = true)).single()
        assertEquals(ServerIssue.UNREACHABLE, mark.issue)
        assertTrue(mark.decided)
    }

    @Test
    fun aSlowServerIsNotAnUnreachableOne() {
        val mark = marks(HeartbeatState(serverReachable = true, slow = true)).single()
        assertEquals(ServerIssue.SLOW, mark.issue)
        assertEquals(emptyList(), newlyUnreachable(emptyList(), listOf(mark)), "no message rises for it")
    }

    @Test
    fun anotherServerAnsweringSlowlyBreathesUnlessItHasWorseTrouble() {
        val marks = serverMarks(
            heather.url, HeartbeatState(), mapOf(iris.url to Trouble.NOT_ANSWERING), saved, false,
            slowOthers = setOf(mint.url, iris.url),
        )
        val expected = listOf("Iris" to ServerIssue.UNREACHABLE, "Mint" to ServerIssue.SLOW)
        assertEquals(expected, marks.map { it.name to it.issue })
    }

    @Test
    fun retryingWinsOverSlow() {
        assertEquals(ServerIssue.RETRYING, marks(HeartbeatState(reconnecting = true, slow = true)).single().issue)
    }

    @Test
    fun aSignInTurnedDownWinsOverDown() {
        assertEquals(ServerIssue.SIGN_IN, marks(HeartbeatState(signInNeeded = true, serverDown = true)).single().issue)
    }

    @Test
    fun othersAreMarkedByTheirTroubleAndSortedByName() {
        val marks = marks(
            HeartbeatState(reconnecting = true),
            mapOf(mint.url to Trouble.NOT_ANSWERING, iris.url to Trouble.SIGN_IN_AGAIN),
        )
        assertEquals(listOf("Heather", "Iris", "Mint"), marks.map { it.name })
        val issues = listOf(ServerIssue.RETRYING, ServerIssue.SIGN_IN, ServerIssue.UNREACHABLE)
        assertEquals(issues, marks.map { it.issue })
    }

    @Test
    fun gettingItsListIsNoTrouble() {
        assertEquals(emptyList(), marks(others = mapOf(mint.url to Trouble.GETTING_ITS_LIST)))
    }

    @Test
    fun offlineModeHasNoMarks() {
        val troubled = mapOf(mint.url to Trouble.NOT_ANSWERING)
        assertEquals(emptyList(), marks(HeartbeatState(serverDown = true), troubled, offline = true))
    }

    @Test
    fun aServerWithNoColourOrNameStillGetsBoth() {
        fun stranger() =
            serverMarks("http://stranger:8080/komga", HeartbeatState(reconnecting = true), emptyMap(), saved, false)
        val mark = stranger().single()
        assertEquals("stranger:8080", mark.name)
        assertEquals(mark.colour, stranger().single().colour, "always the same colour for the same server")
    }

    @Test
    fun noServerShownGivesNoMarkForIt() {
        assertEquals(emptyList(), serverMarks("", HeartbeatState(serverDown = true), emptyMap(), saved, false))
    }

    @Test
    fun onlyNewlyDecidedServersAreNamedAgain() {
        val before = marks(HeartbeatState(serverDown = true))
        val now = marks(HeartbeatState(serverDown = true), mapOf(mint.url to Trouble.NOT_ANSWERING))
        assertEquals(listOf("Mint"), newlyUnreachable(before, now).map { it.name })
        assertEquals(emptyList(), newlyUnreachable(now, now))
        val retrying = marks(HeartbeatState(reconnecting = true))
        assertEquals(listOf("Heather"), newlyUnreachable(retrying, before).map { it.name }, "retrying, then decided")
    }
}
