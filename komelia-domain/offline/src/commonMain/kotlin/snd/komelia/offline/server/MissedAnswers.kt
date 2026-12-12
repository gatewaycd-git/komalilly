// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * fork (11 Dec): whether a server that missed an answer may still only be a short miss. The user's rule for the bud: a
 * problem noticed makes it breathe, one confirmed colours its outline. One miss confirms nothing (a device just
 * unlocked has no network for a moment); another miss [confirmedAfter] the first does, however often it was asked in
 * between.
 */
class MissedAnswers(
    private val confirmedAfter: Duration,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private val mutableUnsure = MutableStateFlow(false)
    private var firstMiss: TimeMark? = null

    /** It missed an answer and that isn't confirmed yet. */
    val unsure: StateFlow<Boolean> = mutableUnsure.asStateFlow()

    fun missed() {
        val first = firstMiss ?: time.markNow().also { firstMiss = it }
        mutableUnsure.value = first.elapsedNow() < confirmedAfter
    }

    /** It answered (a refused sign-in is an answer too), or it is asked afresh. */
    fun forget() {
        firstMiss = null
        mutableUnsure.value = false
    }
}
