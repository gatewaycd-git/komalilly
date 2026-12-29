package snd.komelia.image.panels

import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Finds the panels of a comic page. A small network looks first. Where it isn't sure, [GutterFinder] looks too,
 * and what the two don't agree on is shown as one bigger piece, so that nothing is cut off.
 * A panel that lies on another one is found as one of its own.
 */
class PanelFinder(weights: ByteArray) {
    private val network = PanelNetwork(weights)

    /** @param pixels 0xRRGGBB, row by row. None found: show the whole page. In no reading order. */
    fun find(pixels: IntArray, width: Int, height: Int): List<PanelBox> {
        require(width > 0 && height > 0 && pixels.size >= width * height) { "not a page: $width x $height" }
        val input = PanelNetwork.pageInput(pixels, width, height)
        val found = PanelMapReader(network.panelMaps(input), BusyMap(input)).read()
        if (found.sureness >= SURE_ENOUGH || found.panels.isEmpty()) return found.panels
        return joined(found.panels, GutterFinder(pixels, width, height).find())
    }

    private companion object {
        const val SURE_ENOUGH = 0.4
    }
}

private class Piece(val box: PanelBox, val isAgreedOn: Boolean)

private fun joined(first: List<PanelBox>, second: List<PanelBox>): List<PanelBox> {
    if (first.isEmpty() || second.isEmpty()) return emptyList()
    val left = second.toMutableList()
    val pieces = first.mapTo(mutableListOf()) { box ->
        val alike = second.maxBy { box.likeness(it) }
        if (box.likeness(alike) > 0.8 && left.removeSame(alike)) Piece(box.around(alike), true) else Piece(box, false)
    }
    left.mapTo(pieces) { Piece(it, false) }
    while (joinOnePair(pieces)) Unit
    val panels = pieces.map { it.box }
    if (panels.isWholePage()) return emptyList()
    return panels.sortedWith(compareBy({ (it.top * 12).roundToLong() }, { it.left }))
}

private fun MutableList<PanelBox>.removeSame(box: PanelBox): Boolean {
    val at = indexOfFirst { it === box }
    if (at >= 0) removeAt(at)
    return at >= 0
}

private fun joinOnePair(pieces: MutableList<Piece>): Boolean {
    for (i in pieces.indices) for (j in i + 1 until pieces.size) {
        val a = pieces[i]
        val b = pieces[j]
        if (a.isAgreedOn && b.isAgreedOn) continue
        if (a.box.overlap(b.box) <= 0.12 * min(a.box.area, b.box.area)) continue
        pieces[i] = Piece(a.box.around(b.box), false)
        pieces.removeAt(j)
        return true
    }
    return false
}
