// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * One emission for a burst of changes. A change after a [calm] while is what somebody just did and is passed on
 * [soon]; changes that keep coming (a scan on the server) wait for each other as in [later].
 */
fun <T> Flow<T>.settled(
    soon: SettleTimes = SettleTimes(quiet = 300.milliseconds, atMost = 2.seconds),
    later: SettleTimes = SettleTimes(quiet = 3.seconds, atMost = 30.seconds),
    calm: Duration = 10.seconds,
    clock: TimeSource = TimeSource.Monotonic,
): Flow<Unit> = channelFlow {
    val changes = this@settled.buffer(Channel.CONFLATED).produceIn(this)
    var passedOn: TimeMark? = null
    for (change in changes) {
        val times = if ((passedOn?.elapsedNow() ?: Duration.INFINITE) > calm) soon else later
        val began = clock.markNow()
        do {
            val left = minOf(times.quiet, times.atMost - began.elapsedNow())
            val next = if (left > Duration.ZERO) withTimeoutOrNull(left) { changes.receiveCatching() } else null
            val another = next != null && next.isSuccess
        } while (another)
        send(Unit)
        passedOn = clock.markNow()
    }
}.conflate()
