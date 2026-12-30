package snd.komelia.image.panels

import snd.komelia.image.panels.PanelNetwork.Companion.MAP_HEIGHT
import snd.komelia.image.panels.PanelNetwork.Companion.MAP_WIDTH
import kotlin.math.max
import kotlin.math.min

/**
 * Reads the maps by votes: each point says where the four sides of its panel are, and points that say the same are one
 * panel. Every second point in each direction is asked. The panels that lie on others are read by themselves.
 */
internal class PanelVotes(panel: FloatArray, onTop: FloatArray, sides: List<FloatArray>) {
    private val points = (0 until MAP_WIDTH * MAP_HEIGHT).filter { it % MAP_WIDTH % 2 == 0 && it / MAP_WIDTH % 2 == 0 }
    private val votes = sides.map { side -> FloatArray(points.size) { side[points[it]] } }
    private val lower = Layer(points.indices.filter { panel[points[it]] > 0.5f })
    private val upper = Layer(points.indices.filter { onTop[points[it]] > 0.5f })

    fun readings(): List<List<PanelBox>> = Agreement.entries.map { agreement ->
        val base = lower.panels(agreement)
        val top = upper.panels(agreement).filter { box -> base.none { box.likeness(it) >= 0.7 } }
        val panels = (base + top).map { it.grown(MARGIN) }
        if (panels.isWholePage()) emptyList() else panels
    }

    /**
     * @param likeness how alike two votes must be to mean the same panel
     * @param filled how much of a panel must have voted for it
     */
    private enum class Agreement(val likeness: Float, val filled: Double) {
        NORMAL(0.7f, 0.35),
        LOOSE(0.6f, 0.35),
        CLOSE(0.8f, 0.2),
    }

    private inner class Layer(private val voters: List<Int>) {
        private val candidates = voters.filterIndexed { i, _ -> i % 3 == 0 }

        /** For each kind of agreement and each candidate: who votes the same. */
        private val supporters: Map<Agreement, List<PointSet>> by lazy {
            val sets = Agreement.entries.associateWith { List(candidates.size) { PointSet(points.size) } }
            candidates.forEachIndexed { i, candidate ->
                val box = FloatArray(4) { votes[it][candidate] }
                for (voter in voters) {
                    val likeness = likeness(box, voter)
                    for ((agreement, supporters) in sets) if (likeness > agreement.likeness) supporters[i].add(voter)
                }
            }
            sets
        }

        /** The box most points agree on, then without those points the next one, and so on. */
        fun panels(agreement: Agreement): List<PanelBox> {
            val left = PointSet(points.size).apply { voters.forEach { add(it) } }
            val open = supporters.getValue(agreement).toMutableList()
            val panels = mutableListOf<PanelBox>()
            repeat(MOST_TRIES) {
                val largest = open.maxByOrNull { it.countIn(left) } ?: return panels
                if (largest.countIn(left) < FEWEST_VOTES * points.size) return panels
                val first = largest.pointsIn(left)
                val start = middle(first)
                val again = voters.filter { it in left && likeness(start, it) > agreement.likeness }
                val group = if (again.size >= first.size) again else first
                val box = middle(group)
                val area = (box[2] - box[0]) * (box[3] - box[1])
                if (group.size / points.size.toDouble() / max(area, 1e-6f) < agreement.filled) {
                    // its points may belong to a real panel: only this start is out
                    open.remove(largest)
                } else {
                    group.forEach { left.remove(it) }
                    voters.forEach { if (likeness(box, it) > agreement.likeness - 0.15f) left.remove(it) }
                    val inPage = box.map { it.toDouble().coerceIn(0.0, 1.0) }
                    panels.add(PanelBox(inPage[0], inPage[1], inPage[2], inPage[3]))
                }
            }
            return panels
        }
    }

    private fun middle(group: List<Int>) = FloatArray(4) { middleOf(votes[it], group).toFloat() }

    private fun likeness(box: FloatArray, voter: Int): Float {
        val left = votes[0][voter]
        val top = votes[1][voter]
        val right = votes[2][voter]
        val bottom = votes[3][voter]
        val shared = max(0f, min(box[2], right) - max(box[0], left)) * max(0f, min(box[3], bottom) - max(box[1], top))
        val own = max(0f, right - left) * max(0f, bottom - top)
        return shared / ((box[2] - box[0]) * (box[3] - box[1]) + own - shared + 1e-6f)
    }

    private companion object {
        const val MARGIN = 0.02
        const val FEWEST_VOTES = 0.004
        const val MOST_TRIES = 60
    }
}

private class PointSet(size: Int) {
    private val words = LongArray((size + 63) / 64)

    fun add(point: Int) {
        words[point / 64] = words[point / 64] or (1L shl point % 64)
    }

    fun remove(point: Int) {
        words[point / 64] = words[point / 64] and (1L shl point % 64).inv()
    }

    operator fun contains(point: Int) = words[point / 64] ushr point % 64 and 1L == 1L

    fun countIn(other: PointSet): Int = words.indices.sumOf { (words[it] and other.words[it]).countOneBits() }

    fun pointsIn(other: PointSet): List<Int> = (0 until words.size * 64).filter { it in this && it in other }
}
