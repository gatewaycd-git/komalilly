// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.finder

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Answers kept in memory for a while, so searching the same name again (or going back to the results) doesn't ask
 * the source again. Only successful answers are kept; the oldest go first when it's full. Gone when the app closes.
 */
class ShortCache<V>(
    private val keepFor: Duration = 24.hours,
    private val capacity: Int = 100,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private class Entry<V>(val value: V, val saved: TimeMark)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry<V>>()

    suspend fun get(key: String): V? = mutex.withLock {
        val entry = entries[key] ?: return null
        if (entry.saved.elapsedNow() >= keepFor) {
            entries.remove(key)
            return null
        }
        entry.value
    }

    suspend fun put(key: String, value: V) = mutex.withLock {
        entries.remove(key)
        entries[key] = Entry(value, timeSource.markNow())
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }

    suspend fun clear() = mutex.withLock { entries.clear() }
}
