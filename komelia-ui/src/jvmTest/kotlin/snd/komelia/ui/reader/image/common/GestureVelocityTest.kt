// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Upstream #178: a pinch in the continuous reader flung it back through many pages. */
class GestureVelocityTest {
    private val velocity = GestureVelocity()

    private fun finger(id: Long, time: Long, x: Float, y: Float) = PointerInputChange(
        id = PointerId(id),
        uptimeMillis = time,
        position = Offset(x, y),
        pressed = true,
        previousUptimeMillis = time - 16,
        previousPosition = Offset(x, y),
        previousPressed = true,
        isInitiallyConsumed = false,
    )

    @Test
    fun aOneFingerFlickStillFlings() {
        velocity.start()
        for (frame in 0..6) velocity.track(listOf(finger(1, frame * 16L, 500f, 1000f - frame * 40f)))

        val fling = assertNotNull(velocity.finish())
        assertTrue(fling.y < -1000f, "an upward flick flings up: $fling")
    }

    @Test
    fun aPinchDoesNotFling() {
        velocity.start()
        // two fingers moving apart, the way a pinch zoom reaches the pan handler between zoom steps
        for (frame in 0..6) {
            val spread = frame * 60f
            velocity.track(
                listOf(
                    finger(1, frame * 16L, 500f, 800f - spread),
                    finger(2, frame * 16L, 500f, 1200f + spread),
                )
            )
        }

        // the old tracker saw one finger jumping 400+ pixels every frame and flung hard
        assertNull(velocity.finish())
    }

    @Test
    fun aZoomStepAloneAlsoMeansNoFling() {
        velocity.start()
        velocity.zoomed()
        velocity.track(listOf(finger(1, 0, 500f, 1000f)))
        velocity.track(listOf(finger(1, 16, 500f, 900f)))

        assertNull(velocity.finish())
    }

    @Test
    fun aNewGestureForgetsTheLastOnesSpeed() {
        velocity.start()
        for (frame in 0..6) velocity.track(listOf(finger(1, frame * 16L, 500f, 1000f - frame * 40f)))
        velocity.start()
        // a finger resting in place
        for (frame in 10..16) velocity.track(listOf(finger(3, frame * 16L, 300f, 300f)))

        val fling = assertNotNull(velocity.finish())
        assertTrue(abs(fling.y) < 1f && abs(fling.x) < 1f, "a still finger doesn't fling: $fling")
    }
}
