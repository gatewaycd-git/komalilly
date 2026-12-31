// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.panels

import androidx.compose.ui.unit.IntSize
import snd.komelia.image.ImageRect
import snd.komelia.settings.model.PagedReadingDirection
import snd.komelia.settings.model.PagedReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.PagedReadingDirection.RIGHT_TO_LEFT
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class PanelsSortTest {
    private val page = IntSize(1000, 1500)

    /** @param inOrder the panels as they are read; they are handed over in several other orders */
    private fun assertRead(
        vararg inOrder: ImageRect,
        size: IntSize = page,
        direction: PagedReadingDirection = LEFT_TO_RIGHT
    ) {
        val panels = inOrder.toList()
        repeat(20) { assertEquals(panels, sortPanels(panels.shuffled(Random(it)), size, direction)) }
    }

    private fun ImageRect.mirrored() = copy(left = page.width - right, right = page.width - left)

    /** 30 Days of Night, page 15: the four small ones were read down first, then the next two. */
    @Test
    fun fourSmallPanelsBesideATallOneAreReadInRows() = assertRead(
        ImageRect(150, 130, 700, 890), ImageRect(750, 130, 1090, 480), ImageRect(1130, 130, 1480, 480),
        ImageRect(750, 520, 1090, 890), ImageRect(1130, 520, 1480, 890),
        ImageRect(100, 930, 1540, 1530),
        ImageRect(150, 1560, 800, 2380), ImageRect(830, 1560, 1480, 2380),
        size = IntSize(1625, 2498),
    )

    @Test
    fun fourSmallPanelsBeforeATallOneAreReadInRows() = assertRead(
        ImageRect(20, 20, 300, 480), ImageRect(320, 20, 600, 480),
        ImageRect(20, 500, 300, 980), ImageRect(320, 500, 600, 980),
        ImageRect(620, 20, 980, 980),
        ImageRect(20, 1000, 980, 1480),
    )

    @Test
    fun mangaIsReadFromTheRight() {
        val tall = ImageRect(20, 20, 400, 980)
        val small = listOf(
            ImageRect(420, 20, 690, 480), ImageRect(710, 20, 980, 480),
            ImageRect(420, 500, 690, 980), ImageRect(710, 500, 980, 980),
        )
        val inOrder = (listOf(tall) + small).map { it.mirrored() }
        assertRead(*inOrder.toTypedArray(), direction = RIGHT_TO_LEFT)
    }

    @Test
    fun panelsOfARowNeedNotLineUp() = assertRead(
        ImageRect(20, 20, 480, 480), ImageRect(500, 60, 980, 520),
        ImageRect(20, 500, 480, 980), ImageRect(500, 540, 980, 1020),
    )

    /** What the finder calls a panel's edge can reach into the next one, and slanted ones do. */
    @Test
    fun panelsThatReachIntoEachOtherAreStillInRows() = assertRead(
        ImageRect(0, 0, 540, 520), ImageRect(470, 0, 1000, 560),
        ImageRect(0, 480, 560, 1000), ImageRect(500, 500, 1000, 1000),
        ImageRect(0, 960, 1000, 1500),
    )

    @Test
    fun twoColumnsAreReadOneAfterTheOtherWhereNoRowGoesAcross() = assertRead(
        ImageRect(20, 20, 480, 780), ImageRect(20, 800, 480, 1480),
        ImageRect(500, 20, 980, 400), ImageRect(500, 420, 980, 1100), ImageRect(500, 1120, 980, 1480),
    )

    @Test
    fun aPictureBehindOthersIsReadWhereMostOfItIsSeen() {
        val whole = ImageRect(0, 0, 1000, 1500)
        assertRead(whole, ImageRect(500, 1000, 960, 1450))
        assertRead(ImageRect(40, 40, 960, 400), whole)
        assertRead(ImageRect(40, 40, 960, 300), whole, ImageRect(40, 1200, 480, 1460), ImageRect(520, 1200, 960, 1460))
        assertRead(whole, ImageRect(600, 100, 960, 500), ImageRect(600, 520, 960, 900), ImageRect(600, 920, 960, 1400))
    }

    @Test
    fun oddPanelsAreAllKept() {
        val same = ImageRect(100, 100, 500, 500)
        assertRead()
        assertRead(same)
        assertRead(same, same, same)
        assertRead(ImageRect(100, 200, 100, 200), ImageRect(100, 300, 500, 300))
        assertRead(ImageRect(200, 100, 400, 700), ImageRect(100, 200, 500, 600))
        repeat(300) { seed ->
            val random = Random(seed)
            val panels = List(random.nextInt(2, 30)) {
                val left = random.nextInt(-20, 1000)
                val top = random.nextInt(-20, 1500)
                ImageRect(left, top, left + random.nextInt(0, 700), top + random.nextInt(0, 700))
            }
            for (direction in listOf(LEFT_TO_RIGHT, RIGHT_TO_LEFT)) {
                val sorted = sortPanels(panels, page, direction)
                assertEquals(panels.sortedBy { it.toString() }, sorted.sortedBy { it.toString() }, "seed $seed")
            }
        }
    }
}
