package snd.komelia.image.panels

/**
 * The small trained network that marks where a page's panels are. It takes the page at [PAGE_WIDTH] x [PAGE_HEIGHT]
 * and answers with [MAPS] maps a quarter that size, one after another; [PanelMapReader] knows what they say.
 * Plain loops over arrays, no library.
 */
internal class PanelNetwork(private val layers: List<Layer>) {
    init {
        require(layers.lastOrNull()?.outputs == MAPS) { "not the panel finder's weights" }
    }

    fun panelMaps(page: FloatArray): FloatArray = Run(layers.iterator()).panelMaps(page)

    /** One pass over a page. The layers are taken in the order they are stored in. */
    private class Run(private val layers: Iterator<Layer>) {
        fun panelMaps(page: FloatArray): FloatArray {
            val half = halve(FeatureMap(page, 3, PAGE_HEIGHT, PAGE_WIDTH), layers.next())
            var quarter = halve(half, layers.next())
            repeat(2) { quarter = block(quarter) }
            var eighth = shrinkingBlock(quarter)
            repeat(2) { eighth = block(eighth) }
            var sixteenth = shrinkingBlock(eighth)
            repeat(3) { sixteenth = block(sixteenth) }
            var smallest = shrinkingBlock(sixteenth)
            repeat(2) { smallest = block(smallest) }

            // back up again: what the small maps know of the whole page goes onto the finer ones
            val fromSmallest = mix(smallest, layers.next(), dropNegative = false)
            val fromSixteenth = mix(sixteenth, layers.next(), dropNegative = false)
            val fromEighth = mix(eighth, layers.next(), dropNegative = false)
            val fromQuarter = mix(quarter, layers.next(), dropNegative = false)
            var up = block(addDoubled(fromSmallest, fromSixteenth), withStrips = false)
            up = block(addDoubled(up, fromEighth), addsInput = false)
            up = block(addDoubled(up, fromQuarter))
            return mix(up, layers.next(), dropNegative = false).values
        }

        private fun shrinkingBlock(input: FeatureMap) = block(input, step = 2, withStrips = false, addsInput = false)

        private fun block(
            input: FeatureMap,
            step: Int = 1,
            withStrips: Boolean = true,
            addsInput: Boolean = true,
        ): FeatureMap {
            val square = layers.next()
            val flat = if (withStrips) layers.next() else null
            val upright = if (withStrips) layers.next() else null
            val filtered = if (step == 1) filterEach(input, square, flat, upright) else filterEachHalved(input, square)
            val output = mix(filtered, layers.next(), dropNegative = true)
            if (addsInput) for (i in output.values.indices) output.values[i] += input.values[i]
            return output
        }
    }

    companion object {
        const val PAGE_WIDTH = 384
        const val PAGE_HEIGHT = 512
        const val MAP_WIDTH = 96
        const val MAP_HEIGHT = 128
        const val MAPS = 7

        /** How many layers it takes from the weights file. */
        const val LAYERS = 59

        fun pageInput(pixels: IntArray, width: Int, height: Int): FloatArray =
            shrunk(pixels, width, height, PAGE_WIDTH, PAGE_HEIGHT)
    }
}
