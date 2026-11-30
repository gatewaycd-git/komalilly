// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import snd.komelia.settings.model.ContinuousReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.ContinuousReadingDirection.RIGHT_TO_LEFT
import snd.komelia.settings.model.ContinuousReadingDirection.TOP_TO_BOTTOM
import snd.komelia.ui.reader.image.continuous.panFor
import kotlin.test.Test
import kotlin.test.assertEquals

/** The same directions as the arrow keys (KeyMapState): down and right are -100, left is +100. */
class ContinuousPanTest {
    @Test
    fun forwardIsTheWayTheArrowKeysGo() {
        assertEquals(-100f, panFor(TOP_TO_BOTTOM, 100f))
        assertEquals(-100f, panFor(LEFT_TO_RIGHT, 100f))
        assertEquals(100f, panFor(RIGHT_TO_LEFT, 100f))
        assertEquals(100f, panFor(TOP_TO_BOTTOM, -100f), "back")
    }
}
