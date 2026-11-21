// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.CardSizing
import kotlin.test.Test
import kotlin.test.assertEquals

/** Card size as covers per row: the counts offered, and what a screen change keeps in each mode. */
class CardSizeTest {
    private val tablet = 1240.dp // a 1280 dp landscape tablet less its page margins
    private val phone = 379.dp // a 411 dp phone in portrait less its page margins
    private val tabletWindow = 1280.dp
    private val phoneWindow = 411.dp

    @Test
    fun everyCountWithCoversBetweenTheLimitsIsOffered() {
        assertEquals(3..11, coverCounts(tablet))
        assertEquals(1..3, coverCounts(phone))
        // the saved position runs from the smallest covers to the largest
        assertEquals(listOf(3, 2, 1), smallestCoversFirst(phone))
    }

    @Test
    fun aCountsWidthGivesBackThatCount() {
        for (grid in listOf(tablet, phone)) {
            for (count in coverCounts(grid)) {
                assertEquals(count, coversPerRow(grid, coverWidth(grid, count) - 0.5.dp), "$count on $grid")
            }
        }
    }

    @Test
    fun byDefaultTheSlidersPositionIsKept() {
        val smallest = CardSizing(position = 0f, count = 11, keepCount = false, legacyWidth = 90)
        assertEquals(11, coverCountFor(smallest, tablet, tabletWindow))
        assertEquals(3, coverCountFor(smallest, phone, phoneWindow))
        val largest = CardSizing(position = 1f, count = 3, keepCount = false, legacyWidth = 400)
        assertEquals(3, coverCountFor(largest, tablet, tabletWindow))
        assertEquals(1, coverCountFor(largest, phone, phoneWindow))
        assertEquals(0.5f, sizePosition(tablet, 7))
    }

    @Test
    fun keepingTheCountNeverAddsCovers() {
        val five = CardSizing(position = 0.75f, count = 5, keepCount = true, legacyWidth = 230)
        assertEquals(5, coverCountFor(five, tablet, tabletWindow))
        assertEquals(3, coverCountFor(five, phone, phoneWindow)) // the most that fit
        val two = CardSizing(position = 0.5f, count = 2, keepCount = true, legacyWidth = 180)
        assertEquals(2, coverCountFor(two, tablet, tabletWindow)) // even though 3 would fit
        // switched off again: back to the position
        assertEquals(7, coverCountFor(two.copy(keepCount = false), tablet, tabletWindow))
    }

    @Test
    fun beforeTheSliderIsMovedTheOldWidthDecides() {
        // the old "Absurd" (350): still a few large covers on the tablet
        val absurd = CardSizing(position = null, count = null, keepCount = false, legacyWidth = 350)
        assertEquals(3, coverCountFor(absurd, tablet, tabletWindow))
        assertEquals(1, coverCountFor(absurd, phone, phoneWindow))
        // the old "Small" (150): shrunk on the phone as it was then, so still 3 per row there
        val small = CardSizing(position = null, count = null, keepCount = true, legacyWidth = 150)
        assertEquals(7, coverCountFor(small, tablet, tabletWindow))
        assertEquals(3, coverCountFor(small, phone, phoneWindow))
    }
}
