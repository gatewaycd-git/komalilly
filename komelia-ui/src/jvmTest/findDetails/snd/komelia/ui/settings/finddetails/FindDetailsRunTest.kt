// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import snd.komelia.finder.Confidence
import snd.komelia.finder.FindDetailsCopiesRepository
import snd.komelia.finder.FinderSource
import snd.komelia.finder.Match
import snd.komelia.finder.SearchOutcome
import snd.komelia.finder.SourceProblem
import snd.komelia.finder.SourceResult
import snd.komelia.finder.SourceSeries
import snd.komga.client.series.KomgaSeriesId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The library run on its own: each series searched in turn and sorted into good, maybe, none; ComicVine's hour used
 * up is waited out; the run is kept and picked up again after a restart. (On the test's virtual clock.)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FindDetailsRunTest {
    private class MemoryCopies : FindDetailsCopiesRepository {
        val rows = mutableMapOf<String, String>()
        override suspend fun get(server: String, seriesId: String, kind: String) = rows["$server|$seriesId|$kind"]
        override suspend fun put(server: String, seriesId: String, kind: String, copy: String) {
            rows["$server|$seriesId|$kind"] = copy
        }
        override suspend fun delete(server: String, seriesId: String, kind: String) {
            rows.remove("$server|$seriesId|$kind")
        }
    }

    private fun match(id: String, confidence: Confidence) = Match(
        SourceSeries(FinderSource.COMICVINE, id, "Series $id", startYear = 2019), 100, confidence, emptyList(),
    )

    private fun outcome(vararg matches: Match, comicVineFull: Boolean = false) = SearchOutcome(
        matches = matches.toList(),
        problems = if (comicVineFull) {
            listOf(SourceResult.Failed(FinderSource.COMICVINE, SourceProblem.RateLimited(600)))
        } else emptyList(),
        searched = emptyList(),
        suggestions = emptyList(),
    )

    private val copies = MemoryCopies()
    private val answers = mutableMapOf(
        "a" to mutableListOf(outcome(match("1", Confidence.GOOD))),
        "b" to mutableListOf(outcome(match("2", Confidence.MAYBE))),
        "c" to mutableListOf(outcome()),
    )
    private var searches = 0

    private fun TestScope.run(
        wait: Duration? = 10.minutes,
        scope: kotlinx.coroutines.CoroutineScope = this,
    ) = FindDetailsRun(
        search = { id -> searches++; answers.getValue(id.value).let { if (it.size > 1) it.removeAt(0) else it[0] } },
        comicVineWait = { wait },
        copies = copies,
        server = { "https://komga.example" },
        scope = scope,
        severalEntries = { id -> sagas.add(id.value); id.value == "b" },
    )

    /** The series asked whether their books look like several entries. */
    private val sagas = mutableListOf<String>()

    private val series = listOf("a" to "Alpha", "b" to "Beta", "c" to "Gamma")
        .map { KomgaSeriesId(it.first) to it.second }

    @Test
    fun `a series that isn't a good match is checked for being several entries, a good one isn't`() = runTest {
        val r = run()
        r.start("Comics", series, withBooks = false)
        advanceUntilIdle()
        assertEquals(listOf("b", "c"), sagas)
        assertEquals(listOf(false, true, false), r.state.value!!.items.map { it.severalEntries })
    }

    @Test
    fun `a series looked at from the list is looked up again, the others left as they were`() = runTest {
        answers.getValue("b").add(outcome(match("2", Confidence.LINKED)))
        val r = run()
        r.start("Comics", series, withBooks = false)
        advanceUntilIdle()
        val before = searches
        r.recheck("b")
        advanceUntilIdle()
        assertEquals(before + 1, searches)
        val items = r.state.value!!.items
        assertEquals(FindDetailsRun.Outcome.GOOD, items[1].outcome)
        assertTrue(items[1].linked && items[1].ticked)
        assertEquals(FindDetailsRun.Outcome.NONE, items[2].outcome)
    }

    @Test
    fun `each series is sorted into good, maybe or none, and only good ones start ticked`() = runTest {
        val r = run()
        r.start("Comics", series, withBooks = false)
        advanceUntilIdle()
        val items = r.state.value!!.items
        assertEquals(
            listOf(FindDetailsRun.Outcome.GOOD, FindDetailsRun.Outcome.MAYBE, FindDetailsRun.Outcome.NONE),
            items.map { it.outcome },
        )
        assertEquals(listOf(true, false, false), items.map { it.ticked })
        assertTrue(r.state.value!!.finished)
    }

    @Test
    fun `ComicVine's hour used up is waited out, saying how long, then the same series is tried again`() = runTest {
        answers["b"] = mutableListOf(outcome(comicVineFull = true), outcome(match("2", Confidence.GOOD)))
        val r = run(wait = 10.minutes)
        r.start("Comics", series, withBooks = false)
        runCurrent()
        assertEquals(10.minutes, r.waiting.value)
        assertEquals(FindDetailsRun.Outcome.WAITING, r.state.value!!.items[1].outcome)
        advanceUntilIdle()
        assertNull(r.waiting.value)
        assertEquals(FindDetailsRun.Outcome.GOOD, r.state.value!!.items[1].outcome)
    }

    @Test
    fun `the run is kept and picked up where it was after a restart`() = runTest {
        answers["b"] = mutableListOf(outcome(comicVineFull = true), outcome(match("2", Confidence.MAYBE)))
        val closedApp = kotlinx.coroutines.Job()
        val first = run(scope = this + closedApp)
        first.start("Comics", series, withBooks = true, withCovers = true)
        runCurrent() // Alpha done, waiting on ComicVine for Beta: the app is closed now
        closedApp.cancel()
        val before = searches

        val second = run()
        second.load()
        advanceUntilIdle()
        val items = second.state.value!!.items
        assertTrue(second.state.value!!.withBooks)
        assertTrue(second.state.value!!.withCovers, "the covers choice is kept too")
        assertEquals(FindDetailsRun.Outcome.GOOD, items[0].outcome)
        assertTrue(items.drop(1).all { it.outcome != FindDetailsRun.Outcome.WAITING })
        assertEquals(before + 2, searches, "Alpha isn't searched again")
    }

    @Test
    fun `a run paused by hand stays paused after a restart`() = runTest {
        val closedApp = kotlinx.coroutines.Job()
        val first = run(scope = this + closedApp)
        first.start("Comics", series, withBooks = false)
        first.pause()
        runCurrent()
        closedApp.cancel()
        val second = run()
        second.load()
        advanceUntilIdle()
        assertTrue(second.state.value!!.paused)
        assertTrue(second.state.value!!.items.any { it.outcome == FindDetailsRun.Outcome.WAITING })
    }

    @Test
    fun `paused, nothing more is searched until it's resumed, and a discarded run isn't kept`() = runTest {
        val r = run()
        r.start("Comics", series, withBooks = false)
        r.pause()
        advanceUntilIdle()
        assertTrue(r.state.value!!.items.any { it.outcome == FindDetailsRun.Outcome.WAITING })
        r.resume()
        advanceUntilIdle()
        assertTrue(r.state.value!!.finished)
        r.discard()
        advanceUntilIdle()
        assertNull(r.state.value)
        assertFalse(copies.rows.keys.any { it.endsWith("|run|run") })
    }

    @Test
    fun `a series that can't be read is marked failed and the run goes on`() = runTest {
        val r = FindDetailsRun(
            search = { id -> if (id.value == "b") error("gone") else outcome(match(id.value, Confidence.GOOD)) },
            comicVineWait = { null },
            copies = copies,
            server = { "s" },
            scope = this,
        )
        r.start("Comics", series, withBooks = false)
        advanceUntilIdle()
        assertEquals(FindDetailsRun.Outcome.FAILED, r.state.value!!.items[1].outcome)
        assertEquals(FindDetailsRun.Outcome.GOOD, r.state.value!!.items[2].outcome)
    }
}
