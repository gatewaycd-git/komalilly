// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * fork (the user's crash of 28 Dec): a menu, tooltip or dialog can go away while the window it is in is being laid out,
 * with the list item it belonged to. Compose (1.12.1) still lays it out in that frame and fails with "RootNodeOwner is
 * already disposed". Only that frame is lost: the next one no longer has it, and there is no reason to end the app.
 */
internal class VanishedPopups(private val time: TimeSource = TimeSource.Monotonic) {
    private val lately = ArrayDeque<TimeMark>()

    /** False for any other fault, and for one that comes back at every frame: the window would stand still unsaid. */
    fun isOnlyALostFrame(fault: Throwable): Boolean {
        if (fault !is IllegalArgumentException && fault !is IllegalStateException) return false
        if (fault.message?.contains(DISPOSED) != true) return false
        while (lately.firstOrNull()?.let { it.elapsedNow() > WITHIN } == true) lately.removeFirst()
        lately.addLast(time.markNow())
        return lately.size <= MOST_LOST
    }

    private companion object {
        const val DISPOSED = "RootNodeOwner is already disposed"
        const val MOST_LOST = 5
        val WITHIN = 10.seconds
    }
}
