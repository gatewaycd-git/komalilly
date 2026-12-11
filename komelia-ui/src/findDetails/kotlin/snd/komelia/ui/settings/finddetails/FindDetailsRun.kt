// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import snd.komelia.finder.Confidence
import snd.komelia.finder.FindDetailsCopiesRepository
import snd.komelia.finder.FinderSource
import snd.komelia.finder.SearchOutcome
import snd.komelia.finder.SourceProblem
import snd.komelia.finder.SourceSeries
import snd.komga.client.series.KomgaSeriesId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.ui.settings.finddetails.FindDetailsRun")

/**
 * Find details for many series at once (step 8): each series in turn is searched as the sheet would, and its best
 * match kept as good, maybe or none, for the review list. Nothing is saved here. The run keeps going while the app is
 * used (it lives as long as the app), is kept on the device after each series so it picks up where it left off after
 * a restart, and waits when ComicVine's hourly allowance is used up, saying until when.
 */
class FindDetailsRun(
    /** A series' search, as the sheet makes it (its clues, every source switched on). */
    private val search: suspend (KomgaSeriesId) -> SearchOutcome,
    /** How long until ComicVine answers again, when its hour is used up. */
    private val comicVineWait: suspend () -> Duration?,
    /** Where the run is kept between restarts; null (the web app) keeps it in memory only. */
    private val copies: FindDetailsCopiesRepository?,
    private val server: suspend () -> String,
    private val scope: CoroutineScope,
    /** Whether a series' books look like several entries (an event or saga); asked only when it isn't a good match. */
    private val severalEntries: suspend (KomgaSeriesId) -> Boolean = { false },
) {
    @Serializable
    enum class Outcome { WAITING, GOOD, MAYBE, NONE, FAILED }

    /** One series of the run and what was found for it. */
    @Serializable
    data class Item(
        val seriesId: String,
        val title: String,
        val outcome: Outcome = Outcome.WAITING,
        val match: FoundSeries? = null,
        /** The series was already linked to this entry. */
        val linked: Boolean = false,
        /** Ticked for saving: good matches start ticked, maybes don't. */
        val ticked: Boolean = false,
        /** Its books look like several entries (an event or saga): the list points to "each book is its own entry". */
        val severalEntries: Boolean = false,
    )

    /** The matched entry, as much as the review list and the save need. */
    @Serializable
    data class FoundSeries(
        val source: String,
        val id: String,
        val title: String,
        val startYear: Int? = null,
        val publisher: String? = null,
        val count: Int? = null,
        val coverUrl: String? = null,
        val url: String? = null,
    ) {
        fun toSourceSeries() = SourceSeries(
            source = FinderSource.valueOf(source), id = id, title = title, startYear = startYear,
            publisher = publisher, count = count, coverUrl = coverUrl, url = url,
        )
    }

    @Serializable
    data class State(
        /** What the run covers, as said to the user ("Comics"). */
        val label: String,
        val withBooks: Boolean,
        val items: List<Item>,
        /** fork (10 Dec): the series' covers saved too (asked when starting; a run kept from before has none). */
        val withCovers: Boolean = false,
        val paused: Boolean = false,
        /** The series the last Save wrote, for one Undo of them all. */
        val saved: List<String> = emptyList(),
    ) {
        val done get() = items.count { it.outcome != Outcome.WAITING }
        val finished get() = items.none { it.outcome == Outcome.WAITING }
    }

    private val mutableState = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = mutableState.asStateFlow()

    /** ComicVine's hour is used up: the run waits this long before going on. */
    private val mutableWaiting = MutableStateFlow<Duration?>(null)
    val waiting: StateFlow<Duration?> = mutableWaiting.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private var worker: Job? = null
    private var loaded = false

    /** The run kept from before a restart, picked up again where it was. */
    suspend fun load() {
        if (loaded) return
        loaded = true
        val text = runCatching { copies?.get(server(), RUN_ROW, RUN_KIND) }.getOrNull() ?: return
        val kept = runCatching { json.decodeFromString<State>(text) }.getOrNull() ?: return
        mutableState.value = kept
        // a run paused by hand stays paused
        if (!kept.paused) resume()
    }

    /** Starts a run over [series] (id and title each), replacing any earlier one. */
    fun start(
        label: String,
        series: List<Pair<KomgaSeriesId, String>>,
        withBooks: Boolean,
        withCovers: Boolean = false,
    ) {
        worker?.cancel()
        mutableState.value = State(
            label = label,
            withBooks = withBooks,
            withCovers = withCovers,
            items = series.map { (id, title) -> Item(id.value, title) },
        )
        scope.launch { keep() }
        resume()
    }

    fun pause() = update { it.copy(paused = true) }.also { worker?.cancel(); mutableWaiting.value = null }

    fun resume() {
        val s = mutableState.value ?: return
        if (s.paused) update { it.copy(paused = false) }
        if (worker?.isActive == true || s.finished) return
        worker = scope.launch { work() }
    }

    /** Forgets the run (after saving, or when it's not wanted). */
    fun discard() {
        worker?.cancel()
        mutableState.value = null
        mutableWaiting.value = null
        scope.launch { runCatching { copies?.delete(server(), RUN_ROW, RUN_KIND) } }
    }

    fun tick(seriesId: String, on: Boolean) = update { s ->
        s.copy(items = s.items.map { if (it.seriesId == seriesId && it.match != null) it.copy(ticked = on) else it })
    }

    /**
     * Looks [seriesId] up again (after its own Find details window was opened from the list: it may be linked, or
     * saved, now). Answers are kept a day, so this rarely costs a lookup.
     */
    fun recheck(seriesId: String) {
        update { s ->
            s.copy(
                items = s.items.map {
                    if (it.seriesId != seriesId) it
                    else it.copy(outcome = Outcome.WAITING, match = null, ticked = false)
                },
            )
        }
        resume()
    }

    /** The Save wrote [seriesIds]: kept so one Undo can put them all back. */
    fun saved(seriesIds: List<String>) = update { it.copy(saved = seriesIds) }

    private fun update(change: (State) -> State) {
        val s = mutableState.value ?: return
        mutableState.value = change(s)
        scope.launch { keep() }
    }

    private suspend fun work() {
        while (true) {
            val s = mutableState.value ?: return
            if (s.paused) return
            val next = s.items.firstOrNull { it.outcome == Outcome.WAITING } ?: return
            val wait = lookUp(next)
            if (wait != null) {
                // ComicVine's hour is used up: wait, saying how long, then try the same series again
                mutableWaiting.value = wait
                delay(wait.coerceAtLeast(MIN_WAIT))
                mutableWaiting.value = null
            }
        }
    }

    /** Finds [item]'s best match and records it; returns how long to wait when ComicVine's hour is used up. */
    private suspend fun lookUp(item: Item): Duration? {
        val found = try {
            val outcome = search(KomgaSeriesId(item.seriesId))
            val comicVineFull = outcome.problems.any {
                it.source == FinderSource.COMICVINE && it.problem is SourceProblem.RateLimited
            }
            if (comicVineFull) {
                return comicVineWait() ?: DEFAULT_WAIT
            }
            val best = outcome.matches.firstOrNull()
            when {
                best == null -> item.copy(outcome = Outcome.NONE)
                else -> {
                    val good = best.confidence == Confidence.LINKED || best.confidence == Confidence.GOOD
                    item.copy(
                        outcome = if (good) Outcome.GOOD else Outcome.MAYBE,
                        match = best.series.let { m ->
                            FoundSeries(
                                m.source.name, m.id, m.title, m.startYear, m.publisher, m.count, m.coverUrl, m.url,
                            )
                        },
                        linked = best.confidence == Confidence.LINKED,
                        ticked = good,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn { "Find details run: ${item.title} failed (${e::class.simpleName})" }
            item.copy(outcome = Outcome.FAILED)
        }
        // not a good match: an event or saga collected as one series is several entries, said on its row
        val checked = if (found.outcome == Outcome.GOOD) found else found.copy(
            severalEntries = runCatching { severalEntries(KomgaSeriesId(item.seriesId)) }.getOrDefault(false),
        )
        update { s -> s.copy(items = s.items.map { if (it.seriesId == item.seriesId) checked else it }) }
        return null
    }

    private suspend fun keep() = mutex.withLock {
        val s = mutableState.value ?: return@withLock
        runCatching { copies?.put(server(), RUN_ROW, RUN_KIND, json.encodeToString(State.serializer(), s)) }
            .onFailure { logger.warn { "Find details run: can't keep the run (${it::class.simpleName})" } }
    }

    private companion object {
        const val RUN_ROW = "run"
        const val RUN_KIND = "run"
        val DEFAULT_WAIT = 60.seconds
        val MIN_WAIT = 5.seconds
    }
}
