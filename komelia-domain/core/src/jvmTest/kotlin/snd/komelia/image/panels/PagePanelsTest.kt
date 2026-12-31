package snd.komelia.image.panels

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import snd.komelia.image.ImageFormat
import snd.komelia.image.ImageRect
import snd.komelia.image.KomeliaImage
import snd.komelia.image.ReduceKernel
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The panel finder with the app's own weights, on pages drawn here. */
class PagePanelsTest {
    private val weights = File("../../komelia-ui/src/commonMain/composeResources/files/panel-finder.bin").readBytes()
    private val panels = PagePanels { weights }

    private val grid = listOf(
        ImageRect(40, 40, 390, 390), ImageRect(410, 40, 760, 390),
        ImageRect(40, 410, 760, 780),
        ImageRect(40, 800, 270, 1160), ImageRect(290, 800, 760, 1160),
    )

    private fun page(paper: Color, panels: List<ImageRect>, width: Int = 800, height: Int = 1200): BufferedImage {
        val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val canvas = picture.createGraphics()
        canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        canvas.color = paper
        canvas.fillRect(0, 0, width, height)
        panels.forEachIndexed { i, panel -> canvas.drawPanel(panel, Random(i)) }
        canvas.dispose()
        return picture
    }

    /** Something like a drawing: a background, some shapes with outlines, a frame. */
    private fun Graphics2D.drawPanel(panel: ImageRect, random: Random) {
        val before = clip
        clipRect(panel.left, panel.top, panel.width, panel.height)
        color = Color(random.nextInt(90, 200), random.nextInt(90, 200), random.nextInt(90, 200))
        fillRect(panel.left, panel.top, panel.width, panel.height)
        stroke = BasicStroke(3f)
        repeat(14) {
            val size = random.nextInt(40, 160)
            val x = random.nextInt(panel.left - 40, panel.right)
            val y = random.nextInt(panel.top - 40, panel.bottom)
            color = Color(random.nextInt(256), random.nextInt(256), random.nextInt(256))
            fillOval(x, y, size, size)
            color = Color.BLACK
            drawOval(x, y, size, size)
        }
        clip = before
        color = Color.BLACK
        stroke = BasicStroke(4f)
        drawRect(panel.left, panel.top, panel.width, panel.height)
    }

    /** @param play a box may take in the space up to the next panel, which is 20 wide on these pages, and no more */
    private fun assertPanels(expected: List<ImageRect>, found: List<ImageRect>, play: Int = 20) {
        val inOrder = found.sortedWith(compareBy({ it.top / 100 }, { it.left }))
        assertEquals(expected.size, found.size, "$inOrder")
        expected.zip(inOrder).forEach { (a, b) ->
            val off = listOf(a.left - b.left, a.top - b.top, a.right - b.right, a.bottom - b.bottom).maxOf { abs(it) }
            assertTrue(off <= play, "$a was found as $b")
        }
    }

    @Test
    fun panelsOnWhitePaperAndOnBlack() = runBlocking {
        assertPanels(grid, panels.find(TestImage(page(Color.WHITE, grid))))
        assertPanels(grid, panels.find(TestImage(page(Color.BLACK, grid))))
    }

    @Test
    fun aPanelThatLiesOnAnotherIsOneOfItsOwn() = runBlocking {
        val large = ImageRect(40, 40, 760, 780)
        val inset = ImageRect(420, 480, 700, 720)
        val below = ImageRect(40, 800, 760, 1160)
        val picture = page(Color.WHITE, listOf(large, below))
        val canvas = picture.createGraphics()
        canvas.color = Color.WHITE
        canvas.fillRect(inset.left - 8, inset.top - 8, inset.width + 16, inset.height + 16)
        canvas.drawPanel(inset, Random(7))
        canvas.dispose()

        val (onTop, others) = panels.find(TestImage(picture)).partition { it.width < 400 }
        assertPanels(listOf(large, below), others)
        // no panel beside it, only the picture it lies on: a little more of that does no harm
        assertPanels(listOf(inset), onTop, play = 30)
    }

    @Test
    fun aGrayPageAndOneWithTransparencyAreReadToo() = runBlocking {
        val page = page(Color.WHITE, grid)
        for (bands in listOf(1, 2, 4)) assertPanels(grid, panels.find(TestImage(page, bands)))
    }

    @Test
    fun threePanelsWithWideMarginsAreFound() = runBlocking {
        val panels = listOf(120, 480, 840).map { ImageRect(100, it, 700, it + 280) }
        assertPanels(panels, this@PagePanelsTest.panels.find(TestImage(page(Color.WHITE, panels))), play = 30)
    }

    @Test
    fun aPageWithoutPanelsIsShownWhole() = runBlocking {
        for (paper in listOf(Color.WHITE, Color.BLACK, Color(240, 225, 190))) {
            assertEquals(emptyList(), panels.find(TestImage(page(paper, emptyList()))))
        }
        assertEquals(emptyList(), panels.find(TestImage(page(Color.WHITE, listOf(ImageRect(30, 30, 770, 1170))))))
    }

    @Test
    fun panelsThatLeaveOutMuchOfThePageAreNotEnough() {
        val input = FloatArray(3 * 384 * 512) { if (it % 2 == 0) 1f else 0f }
        val busy = BusyMap(input)
        assertTrue(busy.isMissedBy(emptyList()))
        assertTrue(busy.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.5))))
        assertTrue(busy.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.75))), "a quarter of the drawing is in no panel")
        assertFalse(busy.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.85))))
        assertFalse(busy.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.5), PanelBox(0.0, 0.5, 1.0, 1.0))))

        val blank = BusyMap(FloatArray(input.size) { 1f })
        assertFalse(blank.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.5))), "only paper is left out")
        assertTrue(blank.isMissedBy(listOf(PanelBox(0.0, 0.0, 1.0, 0.3))))
    }

    @Test
    fun sizesNoPageHasAreNoTrouble() = runBlocking {
        for ((width, height) in listOf(1 to 1, 1 to 3, 3 to 2, 2000 to 1, 40 to 30, 700 to 2000)) {
            val image = TestImage(page(Color.WHITE, emptyList(), width, height))
            assertEquals(emptyList(), panels.find(image), "$width x $height")
        }
    }

    @Test
    fun aLargePageIsMadeSmallerFirst() = runBlocking {
        val times = 4
        val large = BufferedImage(800 * times, 1200 * times, BufferedImage.TYPE_INT_RGB)
        large.createGraphics().drawImage(page(Color.WHITE, grid), 0, 0, large.width, large.height, null)
        val image = TestImage(large)

        val found = panels.find(image)

        val expected = grid.map { ImageRect(it.left * times, it.top * times, it.right * times, it.bottom * times) }
        assertPanels(expected, found.sortedBy { it.top / 400 }, play = 20 * times)
        assertEquals(0, image.timesRead, "never taken out in full size")
        assertEquals(1, image.smallerOnes.size)
        assertTrue(image.smallerOnes.single().isClosed)
    }

    @Test
    fun animationsAndLongStripsAreNotLookedAt() = runBlocking {
        val animation = TestImage(page(Color.WHITE, grid), pagesLoaded = 3)
        val strip = TestImage(page(Color.WHITE, emptyList(), 300, 1200))
        assertEquals(emptyList(), panels.find(animation))
        assertEquals(emptyList(), panels.find(strip))
        assertEquals(0, animation.timesRead + strip.timesRead)
    }

    @Test
    fun whateverGoesWrongThePageIsShownWhole() = runBlocking {
        val page = page(Color.WHITE, grid)
        val broken = listOf<suspend () -> ByteArray>(
            { error("no file") }, { ByteArray(0) }, { weights.copyOf(5000) }, { ByteArray(200) { 77 } },
        )
        for (readWeights in broken) assertEquals(emptyList(), PagePanels(readWeights).find(TestImage(page)))
        assertEquals(emptyList(), panels.find(TestImage(page, read = { ByteArray(10) })))
        assertEquals(emptyList(), panels.find(TestImage(page, read = { throw OutOfMemoryError("a large page") })))
        assertPanels(grid, panels.find(TestImage(page)))
    }

    @Test
    fun weightsThatCouldNotBeReadAreReadAgainForTheNextPage() = runBlocking {
        var tries = 0
        val panels = PagePanels { if (++tries == 1) error("not now") else weights }
        val image = TestImage(page(Color.WHITE, grid))
        assertEquals(emptyList(), panels.find(image))
        assertPanels(grid, panels.find(image))
        assertPanels(grid, panels.find(image))
        assertEquals(2, tries)
    }

    @Test
    fun leavingThePageIsNotTakenForAFailure() = runBlocking<Unit> {
        val job = kotlinx.coroutines.Job()
        val image = TestImage(page(Color.WHITE, grid), read = {
            job.cancel()
            throw CancellationException("left")
        })
        assertFailsWith<CancellationException> {
            kotlinx.coroutines.withContext(job) { panels.find(image) }
        }
    }

    @Test
    fun aSideThatOneOpinionPutsFarOffIsPutBack() {
        val panel = PanelBox(0.1, 0.1, 0.9, 0.5)
        val readings = SettledSides(listOf(panel.grown(0.01)), listOf(panel.grown(0.01)))
        fun assertAbout(expected: PanelBox, found: PanelBox) =
            repeat(4) { assertEquals(expected.side(it), found.side(it), 1e-9, "side $it of $found") }

        assertAbout(panel, readings.of(listOf(panel.copy(bottom = 0.35))).single())
        assertAbout(panel, readings.of(listOf(panel.copy(left = 0.0))).single())
        val nearly = panel.copy(right = 0.91)
        assertEquals(nearly, readings.of(listOf(nearly)).single(), "too little to matter")

        val oneIsOff = SettledSides(listOf(panel.grown(0.01)), listOf(PanelBox(0.0, 0.0, 1.0, 0.7)))
        assertAbout(panel, oneIsOff.of(listOf(panel)).single())
    }

    @Test
    fun aSideIsNotPutBackOverThePanelBeside() {
        val upper = PanelBox(0.1, 0.1, 0.9, 0.4)
        val lower = PanelBox(0.1, 0.4, 0.9, 0.9)
        val overlapping = listOf(upper.copy(bottom = 0.55), lower)
        assertEquals(listOf(upper, lower), SettledSides(overlapping, overlapping).of(listOf(upper, lower)))
    }

    @Test
    fun panelsNoReadingHasStayAsTheyAre() {
        val panels = listOf(PanelBox(0.1, 0.1, 0.5, 0.4))
        val elsewhere = listOf(PanelBox(0.6, 0.6, 0.9, 0.9))
        assertEquals(panels, SettledSides(elsewhere, elsewhere).of(panels))
        assertEquals(panels, SettledSides(panels, emptyList()).of(panels))
        assertEquals(panels, SettledSides(emptyList(), panels).of(panels))
        assertEquals(emptyList(), SettledSides(panels, panels).of(emptyList()))
    }

    @Test
    fun pixelsOfEveryKindOfPicture() {
        fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
        assertContentEquals(intArrayOf(0xC8C8C8, 0x010101), pixelsOf(bytes(200, 1), 2, 1, 1))
        assertContentEquals(intArrayOf(0xC8C8C8, 0x010101), pixelsOf(bytes(200, 9, 1, 9), 2, 1, 2))
        assertContentEquals(intArrayOf(0xC80102), pixelsOf(bytes(200, 1, 2), 1, 1, 3))
        assertContentEquals(intArrayOf(0xC80102), pixelsOf(bytes(200, 1, 2, 9), 1, 1, 4))
        assertFailsWith<IllegalArgumentException> { pixelsOf(bytes(1, 2), 1, 1, 3) }
        assertFailsWith<IllegalArgumentException> { pixelsOf(bytes(1, 2), 1, 1, 0) }
    }
}

private class TestImage(
    private val picture: BufferedImage,
    override val bands: Int = 3,
    override val pagesLoaded: Int = 1,
    private val read: (() -> ByteArray)? = null,
) : KomeliaImage {
    override val width = picture.width
    override val height = picture.height
    override val type = if (bands < 3) ImageFormat.GRAYSCALE_8 else ImageFormat.RGBA_8888
    override val pagesTotal = pagesLoaded
    override val pageHeight = height / pagesLoaded
    override val pageDelays: IntArray? = null
    var timesRead = 0
    var isClosed = false
    val smallerOnes = mutableListOf<TestImage>()

    override suspend fun getBytes(): ByteArray {
        timesRead++
        read?.let { return it() }
        return ByteArray(width * height * bands) {
            val pixel = picture.getRGB(it / bands % width, it / bands / width)
            val channel = it % bands
            val isTransparency = (bands == 2 && channel == 1) || channel == 3
            (if (isTransparency) 255 else pixel shr (16 - 8 * (if (bands < 3) 1 else channel))).toByte()
        }
    }

    override suspend fun shrink(factor: Double): KomeliaImage {
        val smaller = BufferedImage((width / factor).toInt(), (height / factor).toInt(), BufferedImage.TYPE_INT_RGB)
        val canvas = smaller.createGraphics()
        canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        canvas.drawImage(picture, 0, 0, smaller.width, smaller.height, null)
        return TestImage(smaller, bands).also { smallerOnes.add(it) }
    }

    override fun close() {
        isClosed = true
    }

    override suspend fun extractArea(rect: ImageRect) = error("not asked for")
    override suspend fun resize(scaleWidth: Int, scaleHeight: Int, linear: Boolean, kernel: ReduceKernel) =
        error("not asked for")
    override suspend fun findTrim() = error("not asked for")
    override suspend fun makeHistogram() = error("not asked for")
    override suspend fun mapLookupTable(table: ByteArray) = error("not asked for")
}
