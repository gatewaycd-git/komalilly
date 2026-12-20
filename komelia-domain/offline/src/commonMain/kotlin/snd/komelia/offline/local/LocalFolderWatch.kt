// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import snd.komelia.offline.server.MissedAnswers
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val logger = KotlinLogging.logger("snd.komelia.offline.local.LocalFolderWatch")

/**
 * fork (11 Dec): keeps up with the folders on the device while the app is on screen: when it comes back to the front
 * (most files are put there with another app) and every [every] while it stays there. Android can't say that something
 * inside a picked folder changed, so the folders are looked at; nothing is read unless something is new.
 *
 * Also tells which folders can't be read ([troubles]), by the user's rule for the bud: one look that fails is only
 * noticed; another at least [confirmedAfter] later confirms it. While one is missing it is looked for every
 * [whileMissing], so a card put back is found soon.
 */
class LocalFolderWatch(
    /** Looks for changed files in the folders that can be read. */
    private val check: suspend () -> Unit,
    /** The folders the app uses that can't be read now. */
    private val missing: suspend () -> List<Trouble.Folder>,
    private val scope: CoroutineScope,
    private val isVisible: Flow<Boolean> = flowOf(true),
    /** The scan made as the app starts; the watch begins after it. */
    private val startupScan: Job? = null,
    private val every: Duration = 60.seconds,
    private val whileMissing: Duration = 15.seconds,
    private val confirmedAfter: Duration = 14.seconds,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    /** A folder that can't be read; [confirmed] once it couldn't twice, some time apart. */
    data class Trouble(val folder: Folder, val confirmed: Boolean) {
        /**
         * [books]: how many, for [Kind.DOWNLOADED_BOOKS]. [noLeave] (fork, 19 Dec): it is there, but the system no
         * longer lets the app read it (after a restore onto a new phone): choosing the same folder again mends it.
         */
        data class Folder(
            val id: String,
            val name: String,
            val colour: Long?,
            val kind: Kind = Kind.LOCAL_LIBRARY,
            val books: Int = 0,
            val noLeave: Boolean = false,
            /** fork (19 Dec): the folder's key (to choose it again at), and the libraries its books are in. */
            val key: String? = null,
            val libraryIds: Set<String> = emptySet(),
        )

        /** What can't be found: a library added from the device, the folder downloads are kept in, or single ones. */
        enum class Kind { LOCAL_LIBRARY, DOWNLOADS, DOWNLOADED_BOOKS }
    }

    private val mutableTroubles = MutableStateFlow<List<Trouble>>(emptyList())
    val troubles: StateFlow<List<Trouble>> = mutableTroubles.asStateFlow()

    private val misses = mutableMapOf<String, MissedAnswers>()
    private val wakeups = Channel<Unit>(Channel.CONFLATED)

    fun start(): Job = scope.launch {
        startupScan?.join()
        isVisible.distinctUntilChanged().collectLatest { visible ->
            while (visible) {
                look()
                withTimeoutOrNull(if (mutableTroubles.value.isEmpty()) every else whileMissing) { wakeups.receive() }
            }
        }
    }

    /** Looks now rather than at the next turn: the window is in front again, or the user asked. */
    fun wake() {
        wakeups.trySend(Unit)
    }

    private suspend fun look() {
        quietly("look for missing folders") { noteMissing(missing()) }
        quietly("check the local libraries") { check() }
    }

    private fun noteMissing(now: List<Trouble.Folder>) {
        misses.keys.retainAll(now.map { it.id }.toSet())
        mutableTroubles.value = now.map { folder ->
            val missed = misses.getOrPut(folder.id) { MissedAnswers(confirmedAfter, time) }
            missed.missed()
            // leave that is gone doesn't come back by looking again: said at once
            Trouble(folder, confirmed = folder.noLeave || !missed.unsure.value)
        }
    }

    private suspend fun quietly(what: String, work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Couldn't $what; tried again at the next turn" }
        }
    }
}
