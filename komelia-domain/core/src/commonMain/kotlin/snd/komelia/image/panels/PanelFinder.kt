package snd.komelia.image.panels

import kotlin.math.roundToInt

/**
 * Finds the panels of a comic page. A small network looks at the whole page, and what it says is read in several ways.
 * The reading most like the others is taken, and a second network looks at each of its boxes close up ([SecondLook]).
 * Where that is far off, the readings have the last word ([SettledSides]).
 * A panel that lies on another one is found as one of its own.
 */
class PanelFinder(weights: ByteArray) {
    private val pageNetwork: PanelNetwork
    private val borderNetwork: BorderNetwork

    init {
        val layers = readLayers(weights)
        pageNetwork = PanelNetwork(layers.take(PanelNetwork.LAYERS))
        borderNetwork = BorderNetwork(layers.drop(PanelNetwork.LAYERS))
    }

    /** @param pixels 0xRRGGBB, row by row. None found: show the whole page. In no reading order. */
    suspend fun find(pixels: IntArray, width: Int, height: Int): List<PanelBox> {
        require(width > 0 && height > 0 && pixels.size >= width * height) { "not a page: $width x $height" }
        val input = PanelNetwork.pageInput(pixels, width, height)
        val busy = BusyMap(input)
        val readings = PanelMapReader(pageNetwork.panelMaps(input), busy).readings()
        if (readings.all { it.isEmpty() }) return emptyList()

        val secondLook = SecondLook(borderNetwork, CutoutSource(pixels, width, height))
        val chosen = mostAlike(readings)
        val corrected = secondLook.corrected(chosen)
        // the margin ends where there is only paper
        val panels = secondLook.finished(corrected).map { busy.drawnIn(it) ?: it }
        if (panels.isWholePage() || busy.isMissedBy(panels)) return emptyList()
        return SettledSides(startedFrom = chosen, cutAlongGutters = readings.first()).of(panels)
    }
}

/** The reading that is most like all the others; of equals the first. */
private fun mostAlike(readings: List<List<PanelBox>>): List<PanelBox> =
    readings.maxBy { one -> (readings.sumOf { likeness(one, it) } * 1000).roundToInt() }

/** How much of two readings is the same, 0 to 1: boxes in pairs, each box in one at most. */
private fun likeness(first: List<PanelBox>, second: List<PanelBox>): Double {
    if (first.isEmpty() && second.isEmpty()) return 1.0
    val partners = arrayOfNulls<Int>(second.size)
    fun findPartner(box: Int, tried: BooleanArray): Boolean {
        for (other in second.indices) {
            if (tried[other] || first[box].likeness(second[other]) <= SAME_BOX) continue
            tried[other] = true
            val taken = partners[other]
            if (taken == null || findPartner(taken, tried)) {
                partners[other] = box
                return true
            }
        }
        return false
    }

    val pairs = first.indices.count { findPartner(it, BooleanArray(second.size)) }
    return 2.0 * pairs / (first.size + second.size)
}

private const val SAME_BOX = 0.85
