// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings

import snd.komelia.settings.model.BadgeKind.COUNT
import snd.komelia.settings.model.BadgeKind.DOWNLOADED
import snd.komelia.settings.model.BadgeKind.DOWNLOADING
import snd.komelia.settings.model.BadgeKind.READ
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgePosition
import snd.komelia.settings.model.ThemeSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** Split and one corner keep their own badge orders; a stored order missing a badge still shows it, last. */
class BadgeOrderTest {
    @Test
    fun splitAndOneCornerEachUseTheirOwnOrder() {
        val theme = ThemeSettings()
        assertEquals(listOf(DOWNLOADED, READ, DOWNLOADING, COUNT), theme.badgeOrder)
        val oneCorner = listOf(READ, COUNT, DOWNLOADED, DOWNLOADING)
        assertEquals(oneCorner, theme.copy(badgePosition = BadgePosition.LEFT).badgeOrder)
        assertEquals(oneCorner, theme.copy(badgePosition = BadgePosition.RIGHT).badgeOrder)
    }

    @Test
    fun aShortOrDuplicatedOrderStillHoldsEveryBadgeOnce() {
        val theme = ThemeSettings(badgeOrderSplit = listOf(COUNT, COUNT, READ))
        assertEquals(listOf(COUNT, READ, DOWNLOADED, DOWNLOADING), theme.badgeOrder)
    }

    @Test
    fun eachBadgeHasItsOwnLookSolidByDefault() {
        val theme = ThemeSettings(badgeLooks = mapOf(COUNT to BadgeLook.OFF))
        assertEquals(BadgeLook.OFF, theme.badgeLook(COUNT))
        assertEquals(BadgeLook.SOLID, theme.badgeLook(READ))
    }
}
