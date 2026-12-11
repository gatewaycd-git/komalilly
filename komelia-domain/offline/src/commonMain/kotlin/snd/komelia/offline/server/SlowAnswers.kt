// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

/** An answer to a server check this slow counts towards [SlowAnswers.slow]. */
const val SLOW_ANSWER_MS = 3_000L

/** An answer this quick ends [SlowAnswers.slow]. Between the two, it stays as it was. */
const val QUICK_ANSWER_MS = 1_500L

/** Slow answers in a row before a server counts as slow (one alone can be a hiccup). */
const val SLOW_ANSWERS_IN_A_ROW = 2

/**
 * fork (10 Dec): whether a server answers its checks slowly, for the bud (its ring breathes in the server's colour).
 * Slow answers in a row make it slow; a quick one ends it; no answer ends it too (being down says more than being
 * slow). Used by the shown server's heartbeat and by the other servers' connections.
 */
class SlowAnswers {
    var slow = false
        private set
    private var inARow = 0

    /** A check answered after [tookMs]; true when this made the server slow just now. */
    fun answered(tookMs: Long): Boolean {
        when {
            tookMs >= SLOW_ANSWER_MS -> {
                inARow++
                if (inARow >= SLOW_ANSWERS_IN_A_ROW && !slow) {
                    slow = true
                    return true
                }
            }

            tookMs < QUICK_ANSWER_MS -> reset()
        }
        return false
    }

    /** A check got no answer (or was asked again): not slow, down or nearly. */
    fun noAnswer() = reset()

    private fun reset() {
        inARow = 0
        slow = false
    }
}
