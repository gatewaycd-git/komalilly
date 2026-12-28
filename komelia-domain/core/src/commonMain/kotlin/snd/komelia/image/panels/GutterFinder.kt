package snd.komelia.image.panels

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds panels by the paper between them, without anything trained: cuts along gutters, straight or slanted up to
 * about 12 degrees, then parts that stand free. Knows only pages whose panels have paper or a drawn line between them.
 */
internal class GutterFinder(pixels: IntArray, private val pageWidth: Int, private val pageHeight: Int) {
    private val scale = min(1.0, LONGEST_SIDE / max(pageWidth, pageHeight))
    private val page = SmallPage(
        pixels, pageWidth, pageHeight,
        max(1, (pageWidth * scale).roundToInt()), max(1, (pageHeight * scale).roundToInt())
    )

    /** None: nothing it is sure enough of. */
    fun find(): List<PanelBox> {
        val lines = BorderLines(page)
        var best: Guess? = null
        for (color in page.paperColors()) {
            val guess = GutterCutter(page, lines, color).guess()
            if (best == null || guess.confidence > best.confidence + 0.03) best = guess
            if (best.confidence > 0.9) break
        }
        if (best == null || best.confidence < LEAST_CONFIDENCE || best.panels.size < 2) return emptyList()
        return best.panels.map {
            PanelBox(
                left = (it.left / scale).toInt() / pageWidth.toDouble(),
                top = (it.top / scale).toInt() / pageHeight.toDouble(),
                right = min(pageWidth.toDouble(), ceil(it.right / scale)).toInt() / pageWidth.toDouble(),
                bottom = min(pageHeight.toDouble(), ceil(it.bottom / scale)).toInt() / pageHeight.toDouble(),
            )
        }
    }

    private companion object {
        const val LONGEST_SIDE = 1100.0
        const val LEAST_CONFIDENCE = 0.60
    }
}

private class Guess(val panels: List<Box>, val confidence: Double)

private class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = width.toLong() * height

    fun overlap(other: Box): Long {
        val x = min(right, other.right).toLong() - max(left, other.left)
        val y = min(bottom, other.bottom).toLong() - max(top, other.top)
        return if (x > 0 && y > 0) x * y else 0
    }

    fun around(other: Box) =
        Box(min(left, other.left), min(top, other.top), max(right, other.right), max(bottom, other.bottom))
}

private val Int.red get() = this shr 16 and 255
private val Int.green get() = this shr 8 and 255
private val Int.blue get() = this and 255
private val Int.brightness get() = (red * 3 + green * 6 + blue) / 10

/** How far two colors are apart. Blue counts less: old paper yellows unevenly. */
private fun difference(a: Int, b: Int): Int =
    max(abs(a.red - b.red), max(abs(a.green - b.green), abs(a.blue - b.blue) * 2 / 3))

private class SmallPage(source: IntArray, sourceWidth: Int, sourceHeight: Int, val width: Int, val height: Int) {
    val pixels = IntArray(width * height)

    init {
        for (y in 0 until height) {
            val top = (y.toLong() * sourceHeight / height).toInt()
            val bottom = max(top + 1, ((y + 1).toLong() * sourceHeight / height).toInt())
            for (x in 0 until width) {
                val left = (x.toLong() * sourceWidth / width).toInt()
                val right = max(left + 1, ((x + 1).toLong() * sourceWidth / width).toInt())
                var red = 0
                var green = 0
                var blue = 0
                for (j in top until bottom) for (i in left until right) {
                    val color = source[j * sourceWidth + i]
                    red += color.red
                    green += color.green
                    blue += color.blue
                }
                val count = (bottom - top) * (right - left)
                pixels[y * width + x] = (red / count shl 16) or (green / count shl 8) or (blue / count)
            }
        }
    }

    /** The few commonest flat colors of the page's rim: one of them is the paper between the panels. */
    fun paperColors(): List<Int> {
        val counts = IntArray(4096)
        val sums = Array(3) { LongArray(4096) }
        val rim = max(6, min(width, height) * 7 / 100)
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            if (x in rim until width - rim && y in rim until height - rim) continue
            val color = pixels[y * width + x]
            val isFlat = difference(color, pixels[y * width + x + 1]) <= 14 &&
                    difference(color, pixels[(y + 1) * width + x]) <= 14
            if (!isFlat) continue
            val kind = (color.red shr 4 shl 8) or (color.green shr 4 shl 4) or (color.blue shr 4)
            counts[kind]++
            sums[0][kind] += color.red.toLong()
            sums[1][kind] += color.green.toLong()
            sums[2][kind] += color.blue.toLong()
        }
        val colors = mutableListOf<Int>()
        repeat(8) {
            val kind = counts.indices.maxBy { counts[it] }
            val count = counts[kind]
            if (colors.size == 3 || count == 0 || count < width * height / 400) return colors
            val color = ((sums[0][kind] / count).toInt() shl 16) or
                    ((sums[1][kind] / count).toInt() shl 8) or (sums[2][kind] / count).toInt()
            counts[kind] = 0
            if (colors.none { difference(it, color) < 40 }) colors.add(color)
        }
        return colors
    }
}

/** Thin light lines with dark on both sides: borders between panels that touch. */
private class BorderLines(private val page: SmallPage) {
    private val width = page.width
    private val height = page.height
    private val upright = BooleanArray(width * height)
    private val flat = BooleanArray(width * height)

    init {
        val brightness = IntArray(width * height) { page.pixels[it].brightness }
        mark(brightness, upright, along = width, across = 1, xRim = REACH + 1, yRim = 2)
        mark(brightness, flat, along = 1, across = width, xRim = 2, yRim = REACH + 1)
    }

    private fun mark(brightness: IntArray, output: BooleanArray, along: Int, across: Int, xRim: Int, yRim: Int) {
        val averages = IntArray(brightness.size)
        val isUpright = across == 1
        for (y in (if (isUpright) 2 else 0) until height - if (isUpright) 2 else 0) {
            for (x in (if (isUpright) 0 else 2) until width - if (isUpright) 0 else 2) {
                val at = y * width + x
                averages[at] = (brightness[at - 2 * along] + brightness[at - along] + brightness[at] +
                        brightness[at + along] + brightness[at + 2 * along]) / 5
            }
        }
        for (y in yRim until height - yRim) for (x in xRim until width - xRim) {
            val at = y * width + x
            var before = 255
            var after = 255
            for (k in 1..REACH) {
                before = min(before, averages[at - k * across])
                after = min(after, averages[at + k * across])
            }
            output[at] = averages[at] - max(before, after) >= LEAST_CONTRAST
        }
    }

    /** The share of a (nearly) straight line that runs along a border; 0 when a long piece of it is missing. */
    fun share(box: Box, isFlat: Boolean, position: Int, slant: Int, length: Int): Double {
        val most = (length * (1 - LEAST_SHARE)).toInt() + 1
        var hits = 0
        var gap = 0
        var missing = 0
        for (i in 0 until length) {
            val across = position + (slant.toLong() * i / length).toInt()
            if (isNear(box, isFlat, across, i)) {
                if (hits == 0 && i > length * LONGEST_END) return 0.0
                hits++
                gap = 0
            } else {
                gap++
                missing++
                if (missing > most || gap > length * LONGEST_GAP) return 0.0
            }
        }
        return if (gap > length * LONGEST_END) 0.0 else hits / length.toDouble()
    }

    private fun isNear(box: Box, isFlat: Boolean, across: Int, along: Int): Boolean {
        for (position in across - 1..across + 1) {
            val x = box.left + if (isFlat) along else position
            val y = box.top + if (isFlat) position else along
            if (x !in 0 until width || y !in 0 until height) continue
            if ((if (isFlat) flat else upright)[y * width + x]) return true
        }
        return false
    }

    companion object {
        const val LEAST_SHARE = 0.85
        private const val REACH = 4
        private const val LEAST_CONTRAST = 24
        private const val LONGEST_END = 0.06
        private const val LONGEST_GAP = 0.20
    }
}

/** Where there is paper of one color, and how much of it in any box. */
private class Paper(val isPaper: BooleanArray, val width: Int, val height: Int) {
    private val sums = IntArray((width + 1) * (height + 1))

    init {
        for (y in 0 until height) {
            var row = 0
            for (x in 0 until width) {
                if (isPaper[y * width + x]) row++
                sums[(y + 1) * (width + 1) + x + 1] = sums[y * (width + 1) + x + 1] + row
            }
        }
    }

    fun count(left: Int, top: Int, right: Int, bottom: Int): Int {
        val l = max(0, left)
        val t = max(0, top)
        val r = min(width, right)
        val b = min(height, bottom)
        if (r <= l || b <= t) return 0
        val stride = width + 1
        return sums[b * stride + r] - sums[t * stride + r] - sums[b * stride + l] + sums[t * stride + l]
    }

    fun isColumn(x: Int, top: Int, bottom: Int) = count(x, top, x + 1, bottom) >= NEARLY_ALL * (bottom - top)
    fun isRow(y: Int, left: Int, right: Int) = count(left, y, right, y + 1) >= NEARLY_ALL * (right - left)

    /** Pulls the sides in over (nearly) only paper; null when nothing is left. */
    fun trimmed(box: Box): Box? {
        var left = box.left
        var top = box.top
        var right = box.right
        var bottom = box.bottom
        var goesOn = true
        while (goesOn && right - left > 3 && bottom - top > 3) {
            goesOn = false
            if (isRow(top, left, right)) {
                top++
                goesOn = true
            }
            if (bottom - top > 3 && isRow(bottom - 1, left, right)) {
                bottom--
                goesOn = true
            }
            if (isColumn(left, top, bottom)) {
                left++
                goesOn = true
            }
            if (right - left > 3 && isColumn(right - 1, top, bottom)) {
                right--
                goesOn = true
            }
        }
        return if (right - left <= 3 || bottom - top <= 3) null else Box(left, top, right, bottom)
    }

    /** Leaves out a scan's dark edge or a page number: whatever is beyond a clear stripe of paper near the side. */
    fun withoutRim(): Box {
        var box = Box(0, 0, width, height)
        repeat(2) { box = withoutRim(box) }
        return box
    }

    private fun withoutRim(box: Box): Box {
        val besides = width * 8 / 100
        val above = height * 7 / 100
        val left = (box.left until besides).lastOrNull { isColumn(it, box.top, box.bottom) }
        val right = (width - besides until box.right).firstOrNull { isColumn(it, box.top, box.bottom) }
        val top = (box.top until above).lastOrNull { isRow(it, box.left, box.right) }
        val bottom = (height - above until box.bottom).firstOrNull { isRow(it, box.left, box.right) }
        return Box(
            left = left ?: box.left,
            top = top ?: box.top,
            right = right?.plus(1) ?: box.right,
            bottom = bottom?.plus(1) ?: box.bottom,
        )
    }

    private companion object {
        const val NEARLY_ALL = 0.975
    }
}

private class GutterCut(
    val isFlat: Boolean,
    val position: Int,
    val slant: Int,
    val thickness: Int,
    val score: Double,
    val isLine: Boolean = false,
)

/** Looks for panels with one color taken as the paper. */
private class GutterCutter(private val page: SmallPage, private val lines: BorderLines, color: Int) {
    private val width = page.width
    private val height = page.height
    private var paper: Paper
    private var isOutside: BooleanArray
    private var widestFlat = 0
    private var widestUpright = 0
    private var usesLines = false
    private val around = IntArray(9)

    init {
        val tolerance = if (color.brightness > 90) 46 else 34
        paper = Paper(BooleanArray(page.pixels.size) { difference(page.pixels[it], color) < tolerance }, width, height)
        isOutside = reachedFromRim(paper.isPaper)
    }

    fun guess(): Guess {
        val whole = paper.trimmed(paper.withoutRim()) ?: return Guess(emptyList(), 0.0)
        // twice: how wide the page's gutters are decides whether a mere line can be one
        cut(whole, mutableListOf(), 0)
        usesLines = true
        val pieces = mutableListOf<Box>()
        cut(whole, pieces, 0)
        val panels = withCaptions(pieces)
        return Guess(panels, confidence(panels, whole))
    }

    /** Paper that joins up with the page's rim through stretches at least three wide. */
    @Suppress("CyclomaticComplexMethod")
    private fun reachedFromRim(isPaper: BooleanArray): BooleanArray {
        val isWide = BooleanArray(isPaper.size)
        for (y in 0 until height) for (x in 0 until width) {
            isWide[y * width + x] = neighbors(x, y).all { isPaper[it] }
        }
        val reached = BooleanArray(isPaper.size)
        val queue = IntArray(isPaper.size)
        var end = 0
        fun visit(at: Int) {
            if (!isWide[at] || reached[at]) return
            reached[at] = true
            queue[end++] = at
        }

        val rim = max(3, min(width, height) * 3 / 100)
        for (y in 0 until height) for (x in 0 until width) {
            if (x !in rim until width - rim || y !in rim until height - rim) visit(y * width + x)
        }
        var next = 0
        while (next < end) {
            val at = queue[next++]
            val x = at % width
            if (x > 0) visit(at - 1)
            if (x < width - 1) visit(at + 1)
            if (at >= width) visit(at - width)
            if (at < width * (height - 1)) visit(at + width)
        }
        val grown = reached.copyOf()
        for (i in 0 until end) {
            for (at in neighbors(queue[i] % width, queue[i] / width)) if (isPaper[at]) grown[at] = true
        }
        return grown
    }

    /** The point itself and those round it, inside the page. */
    private fun neighbors(x: Int, y: Int): IntArray {
        val self = y * width + x
        var i = 0
        for (dy in -1..1) for (dx in -1..1) {
            val isInside = x + dx in 0 until width && y + dy in 0 until height
            around[i++] = if (isInside) (y + dy) * width + x + dx else self
        }
        return around
    }

    private fun cut(untrimmed: Box, output: MutableList<Box>, depth: Int) {
        val box = paper.trimmed(untrimmed) ?: return
        val leastWidth = width * 8 / 100
        val leastHeight = height * 5 / 100
        if (depth > 12 || (box.width < 2 * leastWidth && box.height < 2 * leastHeight)) {
            output.add(box)
            return
        }
        val best = bestGutter(box, leastWidth, leastHeight) ?: bestLine(box, leastWidth, leastHeight)
        if (best == null) {
            output.addAll(freeStandingParts(box))
            return
        }
        if (!best.isLine && best.slant == 0) {
            if (best.isFlat) widestFlat = max(widestFlat, best.thickness)
            else widestUpright = max(widestUpright, best.thickness)
        }
        if (best.slant == 0 || abs(best.slant) < best.thickness) {
            val (first, second) = sides(box, best.isFlat, best.position, best.position)
            cut(first, output, depth + 1)
            cut(second, output, depth + 1)
        } else cutSlanted(box, best, output, depth)
    }

    private fun sides(box: Box, isFlat: Boolean, firstEnd: Int, secondStart: Int): Pair<Box, Box> =
        if (isFlat) Pair(
            Box(box.left, box.top, box.right, box.top + firstEnd),
            Box(box.left, box.top + secondStart, box.right, box.bottom)
        ) else Pair(
            Box(box.left, box.top, box.left + firstEnd, box.bottom),
            Box(box.left + secondStart, box.top, box.right, box.bottom)
        )

    /** The two boxes overlap: while one side is cut further, the other counts as paper. */
    private fun cutSlanted(box: Box, cut: GutterCut, output: MutableList<Box>, depth: Int) {
        val paperBefore = paper
        val outsideBefore = isOutside
        val (first, second) = sides(
            box, cut.isFlat, cut.position + max(0, cut.slant), cut.position + min(0, cut.slant)
        )
        for (isFirst in listOf(true, false)) {
            val isPaper = paperBefore.isPaper.copyOf()
            val outside = outsideBefore.copyOf()
            val length = if (cut.isFlat) box.width else box.height
            val across = if (cut.isFlat) box.height else box.width
            for (i in 0 until length) {
                val gutter = cut.position + (cut.slant.toLong() * i / length).toInt()
                for (j in 0 until across) {
                    if ((j < gutter) == isFirst) continue
                    val at = pointAt(box, cut.isFlat, i, j)
                    isPaper[at] = true
                    outside[at] = true
                }
            }
            paper = Paper(isPaper, width, height)
            isOutside = outside
            cut(if (isFirst) first else second, output, depth + 1)
        }
        paper = paperBefore
        isOutside = outsideBefore
    }

    private fun pointAt(box: Box, isFlat: Boolean, along: Int, across: Int): Int =
        if (isFlat) (box.top + across) * width + box.left + along
        else (box.top + along) * width + box.left + across

    private fun bestGutter(box: Box, leastWidth: Int, leastHeight: Int): GutterCut? {
        val gutters = mutableListOf<GutterCut>()
        addGutters(box, true, leastHeight, gutters)
        addGutters(box, false, leastWidth, gutters)
        var best: GutterCut? = null
        var bestScore = 0.0
        for (gutter in gutters.sortedByDescending { it.score }.take(MOST_TRIES)) {
            if (best != null && gutter.score + 1 < bestScore) break
            val edge = panelEdgeBeside(box, gutter)
            if (edge < LEAST_EDGE || !hasPanelsOnBothSides(box, gutter)) continue
            if (gutter.score + edge > bestScore) {
                bestScore = gutter.score + edge
                best = gutter
            }
        }
        return best
    }

    @Suppress("CyclomaticComplexMethod")
    private fun addGutters(box: Box, isFlat: Boolean, least: Int, output: MutableList<GutterCut>) {
        val length = if (isFlat) box.width else box.height
        val depth = if (isFlat) box.height else box.width
        if (depth < 2 * least) return
        val steepest = (length * 0.21).toInt()
        val step = max(3, length / 60)
        for (slant in -steepest / step * step..steepest step step) {
            val need = if (slant == 0) LEAST_PAPER else LEAST_PAPER_SLANTED
            val low = min(0, slant)
            val high = max(0, slant)
            val shares = DoubleArray(depth) {
                if (it + low < 0 || it + high >= depth) 0.0 else paperAlong(box, isFlat, it, slant, length)
            }
            var start = 0
            while (start < depth) {
                if (shares[start] < need) {
                    start++
                    continue
                }
                var end = start
                var most = 0.0
                while (end < depth && shares[end] >= need) most = max(most, shares[end++])
                val thickness = end - start
                val middle = (start + end) / 2
                if (thickness >= 2 && middle + low >= least && middle + high <= depth - least) {
                    val score = most + min(thickness, 12) * 0.008 - abs(slant) / length.toDouble() * 0.35 +
                            if (isFlat) 0.02 else 0.0
                    output.add(GutterCut(isFlat, middle, slant, thickness, score))
                }
                start = end
            }
        }
    }

    /** The share of paper along a line; 0 for a slanted one as soon as it can't be enough any more. */
    private fun paperAlong(box: Box, isFlat: Boolean, position: Int, slant: Int, length: Int): Double {
        if (slant == 0) {
            val count = if (isFlat) paper.count(box.left, box.top + position, box.right, box.top + position + 1)
            else paper.count(box.left + position, box.top, box.left + position + 1, box.bottom)
            return count / length.toDouble()
        }
        val isPaper = paper.isPaper
        val step = (slant shl 16) / length
        val from = position shl 16
        val most = (length * (1 - LEAST_PAPER_SLANTED)).toInt() + 1
        var missing = 0
        // every 16th point first, then those between: most lines are given up early
        for (offset in SPREAD_OUT) {
            for (i in offset until length step 16) {
                val across = (from + step * i) shr 16
                val at = if (isFlat) (box.top + across) * width + box.left + i
                else (box.top + i) * width + box.left + across
                if (!isPaper[at]) missing++
            }
            if (missing > most) return 0.0
        }
        return (length - missing) / length.toDouble()
    }

    /** A line where panels touch. Not on a page that has real gutters in that direction. */
    private fun bestLine(box: Box, leastWidth: Int, leastHeight: Int): GutterCut? {
        if (!usesLines) return null
        val flat = bestLine(box, true, leastHeight, null)
        return bestLine(box, false, leastWidth, flat)
    }

    @Suppress("CyclomaticComplexMethod")
    private fun bestLine(box: Box, isFlat: Boolean, least: Int, best: GutterCut?): GutterCut? {
        val length = if (isFlat) box.width else box.height
        val depth = if (isFlat) box.height else box.width
        val hasGutters = (if (isFlat) widestFlat else widestUpright) >= REAL_GUTTER
        if (hasGutters || depth < 2 * least || length < (if (isFlat) width else height) * 12 / 100) return best
        val inset = max(4, length / 60)
        val inner = if (isFlat) Box(box.left + inset, box.top, box.right - inset, box.bottom)
        else Box(box.left, box.top + inset, box.right, box.bottom - inset)
        val innerLength = length - 2 * inset
        var found = best
        for (slant in -innerLength * 6 / 100..innerLength * 6 / 100) for (position in least until depth - least) {
            if (position + slant < least || position + slant >= depth - least) continue
            val share = lines.share(inner, isFlat, position, slant, innerLength)
            if (share < BorderLines.LEAST_SHARE) continue
            val score = share - abs(slant) / innerLength.toDouble() * 0.5
            if (score <= (found?.score ?: 0.0)) continue
            if (hasPanelsOnBothSides(box, GutterCut(isFlat, position, slant, 2, score))) {
                val straightened = if (abs(slant) <= 3) 0 else slant
                found = GutterCut(isFlat, position, straightened, 2, score, isLine = true)
            }
        }
        return found
    }

    /** How much of a cut has a panel's edge right beside it, on the weaker side. Only long runs: text has none. */
    private fun panelEdgeBeside(box: Box, cut: GutterCut): Double =
        min(1.0, min(panelEdgeBeside(box, cut, -1), panelEdgeBeside(box, cut, 1)))

    private fun panelEdgeBeside(box: Box, cut: GutterCut, side: Int): Double {
        val length = if (cut.isFlat) box.width else box.height
        val longEnough = min(width * 8 / 100, length * 3 / 10)
        var run = 0
        var gap = 0
        var total = 0
        for (i in 0..length) {
            if (i < length && isPanelBeside(box, cut, side, i, length)) {
                run += gap + 1
                gap = 0
                continue
            }
            gap++
            if (gap > 2 || i == length) {
                if (run >= longEnough) total += run
                run = 0
                gap = 0
            }
        }
        return total / length.toDouble()
    }

    private fun isPanelBeside(box: Box, cut: GutterCut, side: Int, along: Int, length: Int): Boolean {
        val half = cut.thickness / 2
        val reach = max(3, height / 180)
        val depth = if (cut.isFlat) box.height else box.width
        val gutter = cut.position + (cut.slant.toLong() * along / length).toInt()
        for (distance in 0..reach + half) {
            val across = gutter + side * distance
            if (across !in 0 until depth) return false
            if (distance >= half - 1 && !paper.isPaper[pointAt(box, cut.isFlat, along, across)]) return true
        }
        return false
    }

    /** What lies on each side of a cut, looked at in every second point. */
    private class SideContent {
        private var nearest = Int.MAX_VALUE
        private var farthest = -1
        private var first = Int.MAX_VALUE
        private var last = -1
        private var count = 0

        fun add(along: Int, across: Int) {
            count++
            nearest = min(nearest, across)
            farthest = max(farthest, across)
            first = min(first, along)
            last = max(last, along)
        }

        fun isPanel(leastPoints: Int, leastDepth: Int, leastLength: Int) =
            count * 4 >= leastPoints && farthest - nearest >= leastDepth && last - first >= leastLength
    }

    private fun hasPanelsOnBothSides(box: Box, cut: GutterCut): Boolean {
        val length = if (cut.isFlat) box.width else box.height
        val depth = if (cut.isFlat) box.height else box.width
        val before = SideContent()
        val after = SideContent()
        for (i in 0 until length step 2) {
            val gutter = cut.position + (cut.slant.toLong() * i / length).toInt()
            for (j in 0 until depth step 2) {
                if (!paper.isPaper[pointAt(box, cut.isFlat, i, j)]) (if (j < gutter) before else after).add(i, j)
            }
        }
        val leastPoints = width * height * 4 / 1000
        val leastDepth = if (cut.isFlat) height * 4 / 100 else width * 6 / 100
        val leastLength = if (cut.isFlat) width * 8 / 100 else height * 5 / 100
        return listOf(before, after).all { it.isPanel(leastPoints, leastDepth, leastLength) }
    }

    /** What isn't paper, by connected parts, when those are few, big and hardly overlap. Otherwise the box itself. */
    private fun freeStandingParts(box: Box): List<Box> {
        val big = connectedParts(box).filter {
            it.area >= width.toLong() * height * 25 / 1000 &&
                    it.width > width * 8 / 100 && it.height > height * 5 / 100
        }
        if (big.size < 2) return listOf(box)
        val parts = mutableListOf<Box>()
        for (part in big.sortedByDescending { it.area }) {
            if (parts.none { part.overlap(it) > 0.8 * part.area }) parts.add(part)
        }
        if (parts.size < 2 || overlapOf(parts) > parts.sumOf { it.area } * 12 / 100) return listOf(box)
        return parts
    }

    private fun connectedParts(box: Box): List<Box> {
        val parts = mutableListOf<Box>()
        val seen = BooleanArray(box.width * box.height)
        val queue = IntArray(seen.size)
        for (start in seen.indices) {
            if (seen[start] || isOutside[(box.top + start / box.width) * width + box.left + start % box.width]) continue
            var next = 0
            var end = 0
            var left = box.width
            var top = box.height
            var right = 0
            var bottom = 0
            fun visit(x: Int, y: Int) {
                if (x !in 0 until box.width || y !in 0 until box.height) return
                val at = y * box.width + x
                if (seen[at] || isOutside[(box.top + y) * width + box.left + x]) return
                seen[at] = true
                queue[end++] = at
            }
            visit(start % box.width, start / box.width)
            while (next < end) {
                val at = queue[next++]
                val x = at % box.width
                val y = at / box.width
                left = min(left, x)
                right = max(right, x + 1)
                top = min(top, y)
                bottom = max(bottom, y + 1)
                visit(x + 1, y)
                visit(x - 1, y)
                visit(x, y + 1)
                visit(x, y - 1)
            }
            parts.add(Box(box.left + left, box.top + top, box.left + right, box.top + bottom))
        }
        return parts
    }

    private fun overlapOf(boxes: List<Box>): Long {
        var overlap = 0L
        for (i in boxes.indices) for (j in 0 until i) overlap += boxes[i].overlap(boxes[j])
        return overlap
    }

    /** A caption that stands by itself goes to the panel right above or below it; a page number goes away. */
    private fun withCaptions(pieces: List<Box>): List<Box> {
        val (small, big) = pieces.partition {
            it.area < width.toLong() * height * 18 / 1000 || it.width < width * 7 / 100 || it.height < height * 4 / 100
        }
        val panels = big.toMutableList()
        for (piece in small) {
            if (piece.area < width.toLong() * height / 1500) continue
            val at = panelBeside(piece, panels)
            if (at >= 0) panels[at] = panels[at].around(piece)
        }
        while (joinLowStrip(panels)) Unit
        return panels
    }

    /** A low strip exactly as wide as a higher panel beside it is that panel's caption. */
    private fun joinLowStrip(panels: MutableList<Box>): Boolean {
        for (strip in panels.toList()) {
            if (strip.height >= height * 10 / 100 || panels.size < 3) continue
            val others = panels.filter { it !== strip }
            val at = panelBeside(strip, others)
            if (at < 0) continue
            val panel = others[at]
            val play = width * 3 / 100
            val isAsWide = abs(panel.left - strip.left) < play && abs(panel.right - strip.right) < play
            if (panel.height <= strip.height || !isAsWide) continue
            panels.remove(strip)
            panels[at] = panel.around(strip)
            return true
        }
        return false
    }

    private fun panelBeside(piece: Box, panels: List<Box>): Int {
        var found = -1
        var nearest = height * 16 / 1000 + 1
        panels.forEachIndexed { i, panel ->
            val shared = min(panel.right, piece.right) - max(panel.left, piece.left)
            val distance = abs(if (piece.top < panel.top) panel.top - piece.bottom else piece.top - panel.bottom)
            if (shared >= piece.width * 85 / 100 && distance < nearest) {
                nearest = distance
                found = i
            }
        }
        return found
    }

    /** High when the panels fill the page and have paper round them. */
    private fun confidence(panels: List<Box>, whole: Box): Double {
        if (panels.size < 2) return if (panels.isEmpty()) 0.0 else 0.3
        val total = panels.sumOf { it.area }
        val covered = (total - overlapOf(panels)) / whole.area.toDouble()
        val framed = panels.sumOf { paperRound(it) * it.area } / max(1, total)
        var confidence = 0.5 * min(1.0, covered / 0.9) + 0.5 * framed
        if (covered < 0.6) confidence -= 0.3
        if (panels.size > 14) confidence -= 0.3
        return confidence
    }

    /** How much of a panel's outline has paper, or the page's edge, just outside it. */
    private fun paperRound(box: Box): Double {
        val beside = 2
        var found = 0
        var all = 0
        for (x in box.left until box.right step 2) {
            all += 2
            if (box.top - beside <= 0 || paper.count(x, box.top - beside - 1, x + 1, box.top) > 0) found++
            if (box.bottom + beside >= height || paper.count(x, box.bottom, x + 1, box.bottom + beside + 1) > 0) found++
        }
        for (y in box.top until box.bottom step 2) {
            all += 2
            if (box.left - beside <= 0 || paper.count(box.left - beside - 1, y, box.left, y + 1) > 0) found++
            if (box.right + beside >= width || paper.count(box.right, y, box.right + beside + 1, y + 1) > 0) found++
        }
        return found / all.toDouble()
    }

    private companion object {
        const val LEAST_PAPER = 0.80
        const val LEAST_PAPER_SLANTED = 0.88
        const val LEAST_EDGE = 0.55
        const val MOST_TRIES = 40
        const val REAL_GUTTER = 6
        val SPREAD_OUT = intArrayOf(0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15)
    }
}
