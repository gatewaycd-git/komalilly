package snd.komelia.image.panels

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * The second small network: it looks at a cutout of the page around one panel and says where that panel's borders are.
 * It takes a cutout of [SIZE] x [SIZE] with [CHANNELS] channels, see [PageCutout].
 */
internal class BorderNetwork(private val layers: List<Layer>) {

    init {
        require(layers.size == LAYERS) { "not the border network's weights: ${layers.size} layers" }
    }

    /** For the left, top, right and bottom border: how likely it is at each of [PLACES] places across the cutout. */
    fun borders(cutout: FloatArray): List<FloatArray> = Run(layers.iterator()).borders(cutout)

    /** One pass over a cutout. The layers are taken in the order they are stored in. */
    private class Run(private val layers: Iterator<Layer>) {
        fun borders(cutout: FloatArray): List<FloatArray> {
            val half = narrow(halve(FeatureMap(cutout, CHANNELS, SIZE, SIZE), layers.next()))
            var quarter = shrink(half)
            quarter = refine(quarter)
            var eighth = shrink(quarter)
            repeat(2) { eighth = refine(eighth) }
            var sixteenth = shrink(eighth)
            repeat(2) { sixteenth = refine(sixteenth) }
            var smallest = shrink(sixteenth)
            repeat(2) { smallest = refine(smallest) }

            // back up again: what the small maps know of the whole cutout goes onto the finer ones
            sixteenth = addDoubled(mix(smallest, layers.next(), dropNegative = false), sixteenth)
            val fromSixteenth = mix(sixteenth, layers.next(), dropNegative = false)
            val toQuarter = layers.next()
            val toHalf = layers.next()
            eighth = refine(addDoubled(fromSixteenth, eighth))
            quarter = refine(addDoubled(mix(eighth, toQuarter, dropNegative = false), quarter))
            val finest = refine(addDoubled(mix(quarter, toHalf, dropNegative = false), half))
            val votes = mix(finest, layers.next(), dropNegative = false)
            val hints = hints(cutout)
            return List(4) { side -> border(votes, side, hints) }
        }

        private fun narrow(input: FeatureMap) =
            mix(filterEach(input, layers.next(), flat = null, upright = null), layers.next(), dropNegative = true)

        private fun shrink(input: FeatureMap) =
            mix(filterEachHalved(input, layers.next()), layers.next(), dropNegative = true)

        private fun refine(input: FeatureMap): FeatureMap {
            val wide = mix(filterEachByFive(input, layers.next()), layers.next(), dropNegative = true)
            val output = mix(wide, layers.next(), dropNegative = false)
            for (i in output.values.indices) output.values[i] += input.values[i]
            return output
        }

        /**
         * Each point votes for a border at its place, and says how much it is to be heard. For the left and right
         * border the points of a column are taken together, for the top and bottom one those of a row.
         */
        private fun border(votes: FeatureMap, side: Int, hints: FeatureMap): FloatArray {
            val isColumn = side % 2 == 0
            val signals = FloatArray(5 * PLACES)
            for (place in 0 until PLACES) {
                signals[place] = heard(votes, side, place, isColumn)
                signals[PLACES + place] = highest(votes, side, place, isColumn)
                for (hint in 0 until 3) signals[(2 + hint) * PLACES + place] = highest(hints, hint, place, isColumn)
            }
            val gathered = alongLine(FeatureMap(signals, 5, 1, PLACES), layers.next())
            for (i in gathered.values.indices) gathered.values[i] = max(0f, gathered.values[i])
            val corrections = alongLine(gathered, layers.next()).values
            return likelihoods(FloatArray(PLACES) { signals[it] + corrections[it] })
        }

        private fun heard(votes: FeatureMap, side: Int, place: Int, isColumn: Boolean): Float {
            val weights = likelihoods(FloatArray(PLACES) { votes.values[index(4 + side, place, it, isColumn)] })
            var sum = 0f
            for (i in 0 until PLACES) sum += votes.values[index(side, place, i, isColumn)] * weights[i]
            return sum
        }

        private fun highest(map: FeatureMap, channel: Int, place: Int, isColumn: Boolean): Float =
            (0 until PLACES).maxOf { map.values[index(channel, place, it, isColumn)] }

        private fun index(channel: Int, place: Int, i: Int, isColumn: Boolean): Int =
            (channel * PLACES + if (isColumn) i else place) * PLACES + if (isColumn) place else i

        /** The cutout's last three channels (the box, the spot, the page) at half the size. */
        private fun hints(cutout: FloatArray): FeatureMap {
            val output = FloatArray(3 * PLACES * PLACES)
            for (channel in 0 until 3) for (y in 0 until PLACES) for (x in 0 until PLACES) {
                val at = ((channel + 3) * SIZE + y * 2) * SIZE + x * 2
                output[(channel * PLACES + y) * PLACES + x] =
                    (cutout[at] + cutout[at + 1] + cutout[at + SIZE] + cutout[at + SIZE + 1]) / 4
            }
            return FeatureMap(output, 3, PLACES, PLACES)
        }
    }

    companion object {
        const val SIZE = 128
        const val CHANNELS = 6
        const val PLACES = 64
        const val LAYERS = 54
    }
}

/** A filter five wide along a single line, over all channels. */
private fun alongLine(input: FeatureMap, layer: Layer): FeatureMap {
    val width = input.width
    val output = FloatArray(layer.outputs * width)
    for (c in 0 until layer.outputs) for (x in 0 until width) {
        var sum = layer.bias[c]
        for (channel in 0 until layer.inputs) for (from in max(0, x - 2)..min(width - 1, x + 2)) {
            val weight = layer.weights[(c * layer.inputs + channel) * 5 + from - x + 2]
            sum += weight * input.values[channel * width + from]
        }
        output[c * width + x] = sum
    }
    return FeatureMap(output, layer.outputs, 1, width)
}

private fun likelihoods(scores: FloatArray): FloatArray {
    val highest = scores.max()
    val shares = FloatArray(scores.size) { exp(scores[it] - highest) }
    val sum = shares.sum()
    for (i in shares.indices) shares[i] /= sum
    return shares
}
