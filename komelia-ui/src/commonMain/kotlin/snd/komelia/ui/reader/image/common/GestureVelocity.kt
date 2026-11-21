// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.util.VelocityTracker

/**
 * How fast a drag was going when the finger lifted, for the fling that follows (upstream #178). Every finger's
 * movement used to go into one tracker, so a pinch, two fingers moving apart, read as one finger jumping across the
 * screen: the fling then threw the continuous reader back through many pages. Now one finger is followed, each
 * gesture starts afresh, and a gesture that had two fingers down doesn't fling at all.
 */
class GestureVelocity {
    private val tracker = VelocityTracker()
    private var followed: PointerId? = null
    private var severalFingers = false

    /** A new gesture: forget the last one. */
    fun start() {
        tracker.resetTracking()
        followed = null
        severalFingers = false
    }

    /** A zoom is a two-finger gesture, so this one won't fling. */
    fun zoomed() {
        severalFingers = true
    }

    fun track(changes: List<PointerInputChange>) {
        if (changes.count { it.pressed } > 1) severalFingers = true
        val change = changes.firstOrNull { it.id == followed } ?: changes.firstOrNull() ?: return
        if (change.id != followed) {
            // another finger: its positions don't continue the last one's
            tracker.resetTracking()
            followed = change.id
        }
        tracker.addPosition(change.uptimeMillis, change.position)
    }

    /** The speed to fling with, or null for no fling (a two-finger gesture); either way the gesture is over. */
    fun finish(): Offset? {
        val velocity = if (severalFingers) null else tracker.calculateVelocity().let { Offset(it.x, it.y) }
        start()
        return velocity
    }
}
