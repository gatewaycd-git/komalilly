// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Keeps one source's requests under its limits: never two closer than [minGap], and at most [perWindow] in any
 * [window]. A request that would break a limit waits for its turn; when the wait would be longer than [maxWait]
 * it is refused at once as [SourceProblem.RateLimited] instead (a search shouldn't hang for minutes).
 * A source that answers "too many requests" blocks the gate for as long as it asked ([blockFor]).
 */
class RequestGate(
    private val minGap: Duration,
    private val perWindow: Int,
    private val window: Duration,
    private val maxWait: Duration = 10.seconds,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private val mutex = Mutex()
    private val sent = ArrayDeque<TimeMark>()
    private var blockedUntil: TimeMark? = null

    /** Waits for this request's turn (or refuses it), then counts it as sent. */
    suspend fun enter() {
        val wait = mutex.withLock {
            val wait = waitNeeded()
            if (wait > maxWait) throw SourceProblem.RateLimited(wait.inWholeSeconds.coerceAtLeast(1))
            // the turn is taken now, so requests waiting behind this one count from it
            sent.addLast(timeSource.markNow() + wait)
            wait
        }
        if (wait.isPositive()) delay(wait)
    }

    /** The source said "too many requests": nothing more until [duration] has passed. */
    suspend fun blockFor(duration: Duration) = mutex.withLock {
        val until = timeSource.markNow() + duration
        val current = blockedUntil
        // keep whichever block ends later (time left on the current one is minus its elapsed time)
        if (current == null || -current.elapsedNow() < duration) blockedUntil = until
    }

    private fun waitNeeded(): Duration {
        while (sent.isNotEmpty() && sent.first().elapsedNow() >= window) sent.removeFirst()
        var wait = Duration.ZERO
        blockedUntil?.let { wait = maxOf(wait, -it.elapsedNow()) }
        sent.lastOrNull()?.let { wait = maxOf(wait, minGap - it.elapsedNow()) }
        if (sent.size >= perWindow) wait = maxOf(wait, window - sent.first().elapsedNow())
        return wait
    }

    companion object {
        /** AniList: 90 a minute, 30 while its API is degraded; stay at the lower one. */
        fun aniList(timeSource: TimeSource = TimeSource.Monotonic) =
            RequestGate(minGap = 1.seconds, perWindow = 25, window = 1.minutes, timeSource = timeSource)

        /** MangaUpdates publishes no number: one a second, 30 a minute. */
        fun mangaUpdates(timeSource: TimeSource = TimeSource.Monotonic) =
            RequestGate(minGap = 1.seconds, perWindow = 30, window = 1.minutes, timeSource = timeSource)

        /** ComicVine: 200 per resource an hour, and blocks fast bursts ("velocity detection"). */
        fun comicVine(timeSource: TimeSource = TimeSource.Monotonic) =
            RequestGate(minGap = 1.5.seconds, perWindow = 180, window = 1.hours, timeSource = timeSource)
    }
}
