// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.faults

import kotlinx.io.files.Path
import snd.komelia.faults.Fault.Outcome
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FaultLogTest {
    private val folder: File = Files.createTempDirectory("faults").toFile()
    private val file = folder.resolve("faults.json")
    private var now = 1_000L

    private fun log() = FaultLog(Path(file.path), "Test 1") { now }

    @AfterTest
    fun removeFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun `the newest is first, and they are still there when the app starts again`() {
        log().add(IllegalStateException("one"), Outcome.WENT_ON)
        now = 2_000
        log().add(IllegalStateException("two"), Outcome.STARTED_AGAIN)

        val faults = log().all()
        assertEquals(listOf(2_000L, 1_000L), faults.map { it.at })
        assertEquals(listOf(Outcome.STARTED_AGAIN, Outcome.WENT_ON), faults.map { it.outcome })
        assertContains(faults.first().details, "two")
        assertEquals("Test 1", faults.first().system)
        assertEquals(listOf("faults.json"), folder.list()?.toList())
    }

    @Test
    fun `only the last ones are kept`() {
        val log = log()
        repeat(FaultLog.MOST_KEPT + 5) { log.add(IllegalStateException("number $it."), Outcome.WENT_ON) }

        assertEquals(FaultLog.MOST_KEPT, log.all().size)
        assertContains(log.all().first().details, "number ${FaultLog.MOST_KEPT + 4}.")
    }

    @Test
    fun `one that keeps coming back is one entry that counts`() {
        val log = log()
        log.add(IllegalStateException("other"), Outcome.WENT_ON)
        val again = IllegalStateException("again")
        repeat(50) {
            now++
            log.add(again, Outcome.WENT_ON)
        }

        assertEquals(listOf(50, 1), log.all().map { it.times })
        assertEquals(now, log.all().first().at)
    }

    @Test
    fun `when starting again didn't help, the last one says that the app closed`() {
        val log = log()
        log.lastOneClosedIt()
        assertEquals(emptyList(), log.all())

        log.add(IllegalStateException("one"), Outcome.STARTED_AGAIN)
        log.add(IllegalStateException("two"), Outcome.STARTED_AGAIN)
        log.lastOneClosedIt()
        assertEquals(listOf(Outcome.CLOSED, Outcome.STARTED_AGAIN), log.all().map { it.outcome })
    }

    @Test
    fun `a very long one keeps what failed and what caused it`() {
        val cause = IllegalArgumentException("the cause")
        log().add(IllegalStateException("what failed" + "x".repeat(100_000), cause), Outcome.CLOSED)

        val details = log().all().single().details
        assertTrue(details.length < 21_000)
        assertContains(details, "what failed")
        assertContains(details, "the cause")
    }

    @Test
    fun `a damaged file is an empty list, and the next fault is kept again`() {
        file.writeText("[{\"at\": 12")
        assertEquals(emptyList(), log().all())

        log().add(IllegalStateException("after"), Outcome.WENT_ON)
        assertEquals(1, log().all().size)
    }

    @Test
    fun `what only a later version knows doesn't lose the list`() {
        file.writeText(
            """[{"at": 5, "appVersion": "9.0.0", "system": "", "details": "d", "outcome": "FLEW_AWAY", "new": 1}]"""
        )
        assertEquals(Outcome.CLOSED, log().all().single().outcome)
    }

    @Test
    fun `a folder that can't be written to doesn't get in the way`() {
        val log = FaultLog(Path(folder.resolve("missing/faults.json").path))
        log.add(IllegalStateException("one"), Outcome.WENT_ON)
        assertEquals(emptyList(), log.all())
    }

    @Test
    fun `the list can be emptied, also when it is empty`() {
        log().add(IllegalStateException("one"), Outcome.WENT_ON)
        assertTrue(log().clear())
        assertEquals(emptyList(), log().all())
        assertTrue(log().clear())
    }
}
