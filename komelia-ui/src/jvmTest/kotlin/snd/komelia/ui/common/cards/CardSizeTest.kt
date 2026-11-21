// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The named card sizes: saved widths snap to a size, and the size scales with the window. */
class CardSizeTest {

    @Test
    fun savedWidthsSnapToTheNearestSize() {
        assertEquals(CardSize.SMALL, CardSize.nearest(150))
        assertEquals(CardSize.MEDIUM, CardSize.nearest(160)) // halfway between Small and Medium: the larger
        assertEquals(CardSize.LARGE, CardSize.nearest(190))
        assertEquals(CardSize.EXTRA_LARGE, CardSize.nearest(220)) // halfway between Large and Extra Large
        assertEquals(CardSize.EXTRA_EXTRA_LARGE, CardSize.nearest(290))
        assertEquals(CardSize.ABSURD, CardSize.nearest(350))
    }

    @Test
    fun widthsOutsideTheRangeSnapToTheEnds() {
        assertEquals(CardSize.SMALL, CardSize.nearest(80))
        assertEquals(CardSize.ABSURD, CardSize.nearest(900))
    }

    @Test
    fun onTheReferenceWindowSizesAreExactlyTheirWidth() {
        for (size in CardSize.entries) {
            assertEquals(size.width.dp, scaledCardWidth(size.width.dp, REFERENCE_WINDOW_WIDTH))
        }
    }

    @Test
    fun smallerWindowsShrinkCoversLessThanTheWindowShrinks() {
        val phone = 411.dp // a phone in portrait, about a third of the reference width
        val large = scaledCardWidth(CardSize.LARGE.width.dp, phone)
        assertTrue(large < 200.dp, "smaller than on the tablet: $large")
        assertTrue(large > 200.dp * (411f / 1280f), "but not proportionally smaller: $large")
    }

    @Test
    fun aWidthBetweenSizesIsShownAtItsSize() {
        assertEquals(240.dp, scaledCardWidth(220.dp, REFERENCE_WINDOW_WIDTH))
    }
}
