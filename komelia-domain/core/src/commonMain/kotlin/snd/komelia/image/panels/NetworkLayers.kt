package snd.komelia.image.panels

import kotlin.math.max
import kotlin.math.min

/** Values channel by channel, each channel row by row. */
internal class FeatureMap(val values: FloatArray, val channels: Int, val height: Int, val width: Int)

internal class Layer(val weights: FloatArray, val bias: FloatArray, val outputs: Int, val inputs: Int)

/**
 * The file: per layer five numbers (outputs, inputs, height, width, 1 for two bytes a weight),
 * then scales, biases and weights.
 */
internal fun readLayers(bytes: ByteArray): List<Layer> {
    val layers = mutableListOf<Layer>()
    var at = 0
    fun byte() = bytes[at++].toInt() and 255
    fun int() = byte() or (byte() shl 8) or (byte() shl 16) or (byte() shl 24)
    fun float() = Float.fromBits(int())
    while (at < bytes.size) {
        val outputs = int()
        val inputs = int()
        val perOutput = inputs * int() * int()
        val isTwoBytes = int() == 1
        val scales = FloatArray(outputs) { float() }
        val bias = FloatArray(outputs) { float() }
        val weights = FloatArray(outputs * perOutput) {
            val stored = if (isTwoBytes) (byte() or (byte() shl 8)).toShort().toInt() else byte().toByte().toInt()
            stored * scales[it / perOutput]
        }
        layers.add(Layer(weights, bias, outputs, inputs))
    }
    return layers
}

// The loops that take the time. Each is a small function of its own, so that it is compiled well on every device.

internal fun addScaled(output: FloatArray, at: Int, input: FloatArray, from: Int, factor: Float, count: Int) {
    for (j in 0 until count) output[at + j] += factor * input[from + j]
}

/** Four at once: the weights at [w] and after it, each for the input that starts at its [starts]. */
private fun addFourScaled(
    output: FloatArray, at: Int, input: FloatArray, starts: Starts, weights: FloatArray, w: Int, count: Int
) {
    val a = starts.a
    val b = starts.b
    val c = starts.c
    val d = starts.d
    val p = weights[w]
    val q = weights[w + 1]
    val r = weights[w + 2]
    val s = weights[w + 3]
    for (j in 0 until count) {
        output[at + j] += p * input[a + j] + q * input[b + j] + r * input[c + j] + s * input[d + j]
    }
}

private class Starts {
    var a = 0
    var b = 0
    var c = 0
    var d = 0

    fun from(first: Int, distance: Int): Starts {
        a = first
        b = first + distance
        c = b + distance
        d = c + distance
        return this
    }
}

private fun addRowOfThree(
    output: FloatArray, at: Int, input: FloatArray, from: Int, weights: FloatArray, w: Int, count: Int
) {
    val p = weights[w]
    val q = weights[w + 1]
    val r = weights[w + 2]
    for (j in 0 until count) {
        output[at + j] += p * input[from + j - 1] + q * input[from + j] + r * input[from + j + 1]
    }
}

private fun addRowOfNine(
    output: FloatArray, at: Int, input: FloatArray, from: Int, weights: FloatArray, w: Int, count: Int
) {
    val a = weights[w]
    val b = weights[w + 1]
    val c = weights[w + 2]
    val d = weights[w + 3]
    val e = weights[w + 4]
    val f = weights[w + 5]
    val g = weights[w + 6]
    val h = weights[w + 7]
    val i = weights[w + 8]
    for (j in 0 until count) {
        val x = from + j
        output[at + j] += a * input[x - 4] + b * input[x - 3] + c * input[x - 2] + d * input[x - 1] + e * input[x] +
                f * input[x + 1] + g * input[x + 2] + h * input[x + 3] + i * input[x + 4]
    }
}

private fun addRowOfFive(
    output: FloatArray, at: Int, input: FloatArray, from: Int, weights: FloatArray, w: Int, count: Int
) {
    val a = weights[w]
    val b = weights[w + 1]
    val c = weights[w + 2]
    val d = weights[w + 3]
    val e = weights[w + 4]
    for (j in 0 until count) {
        val x = from + j
        output[at + j] += a * input[x - 2] + b * input[x - 1] + c * input[x] + d * input[x + 1] + e * input[x + 2]
    }
}

private fun dropNegative(values: FloatArray, from: Int, count: Int) {
    for (j in from until from + count) values[j] = max(0f, values[j])
}

/** Adds up [inputs] rows of [input], [distance] apart, each times its weight. */
private fun addWeighted(
    output: FloatArray, at: Int, input: FloatArray, from: Int, distance: Int,
    layer: Layer, firstWeight: Int, inputs: Int, count: Int, starts: Starts,
) {
    var i = 0
    while (i + 3 < inputs) {
        val four = starts.from(from + i * distance, distance)
        addFourScaled(output, at, input, four, layer.weights, firstWeight + i, count)
        i += 4
    }
    while (i < inputs) {
        addScaled(output, at, input, from + i * distance, layer.weights[firstWeight + i], count)
        i++
    }
}

private fun outputOf(layer: Layer, channelSize: Int): FloatArray {
    val output = FloatArray(layer.outputs * channelSize)
    for (c in 0 until layer.outputs) output.fill(layer.bias[c], c * channelSize, (c + 1) * channelSize)
    return output
}

/** Every output is a mix of all inputs at the same spot (1x1). A few rows at a time, so they stay in the cache. */
internal fun mix(input: FeatureMap, layer: Layer, dropNegative: Boolean): FeatureMap {
    val size = input.height * input.width
    val output = outputOf(layer, size)
    val starts = Starts()
    for (from in 0 until size step input.width * 4) {
        val count = min(input.width * 4, size - from)
        for (c in 0 until layer.outputs) {
            val at = c * size + from
            addWeighted(output, at, input.values, from, size, layer, c * layer.inputs, layer.inputs, count, starts)
            if (dropNegative) dropNegative(output, at, count)
        }
    }
    return FeatureMap(output, layer.outputs, input.height, input.width)
}

/** 3x3 over all channels at every second pixel: half the width, half the height. */
internal fun halve(input: FeatureMap, layer: Layer): FeatureMap {
    val height = input.height / 2
    val width = input.width / 2
    val output = outputOf(layer, height * width)
    val neighbors = layer.inputs * 9
    val gathered = FloatArray(neighbors * width)
    val starts = Starts()
    for (y in 0 until height) {
        gatherNeighbors(input, y, width, gathered)
        for (c in 0 until layer.outputs) {
            val at = (c * height + y) * width
            addWeighted(output, at, gathered, 0, width, layer, c * neighbors, neighbors, width, starts)
            dropNegative(output, at, width)
        }
    }
    return FeatureMap(output, layer.outputs, height, width)
}

/** The nine neighbors of every second pixel of a row, side by side, 0 beyond the rim. */
private fun gatherNeighbors(input: FeatureMap, y: Int, width: Int, output: FloatArray) {
    for (channel in 0 until input.channels) for (dy in 0 until 3) for (dx in 0 until 3) {
        val at = (channel * 9 + dy * 3 + dx) * width
        val sourceY = y * 2 + dy - 1
        if (sourceY !in 0 until input.height) output.fill(0f, at, at + width)
        else copyEverySecond(input, (channel * input.height + sourceY) * input.width, dx - 1, output, at, width)
    }
}

private fun copyEverySecond(input: FeatureMap, from: Int, shift: Int, output: FloatArray, at: Int, count: Int) {
    for (x in 0 until count) {
        val sourceX = x * 2 + shift
        output[at + x] = if (sourceX in 0 until input.width) input.values[from + sourceX] else 0f
    }
}

/** One channel at a time with a rim of zeros, so the filters need not look out for the edge. */
private class Padded(private val input: FeatureMap) {
    val stride = input.width + 2 * RIM
    val values = FloatArray((input.height + 2 * RIM) * stride)

    fun load(channel: Int) {
        for (y in 0 until input.height) {
            val from = (channel * input.height + y) * input.width
            input.values.copyInto(values, start(y), from, from + input.width)
        }
    }

    fun start(y: Int) = (y + RIM) * stride + RIM

    companion object {
        const val RIM = 4
    }
}

/** Every channel by itself: 3x3, and a long flat and a long upright strip that see a border as a whole. */
internal fun filterEach(input: FeatureMap, square: Layer, flat: Layer?, upright: Layer?): FeatureMap {
    val width = input.width
    val padded = Padded(input)
    val output = outputOf(square, input.height * width)
    val starts = Starts()
    for (c in 0 until input.channels) {
        padded.load(c)
        val w = c * 9
        for (y in 0 until input.height) {
            val at = (c * input.height + y) * width
            val from = padded.start(y)
            for (dy in 0 until 3) {
                val row = from + (dy - 1) * padded.stride
                addRowOfThree(output, at, padded.values, row, square.weights, w + dy * 3, width)
            }
            if (flat != null) addRowOfNine(output, at, padded.values, from, flat.weights, w, width)
            if (upright != null) {
                val above = starts.from(from - 4 * padded.stride, padded.stride)
                addFourScaled(output, at, padded.values, above, upright.weights, w, width)
                addScaled(output, at, padded.values, from, upright.weights[w + 4], width)
                val below = starts.from(from + padded.stride, padded.stride)
                addFourScaled(output, at, padded.values, below, upright.weights, w + 5, width)
            }
        }
    }
    return FeatureMap(output, input.channels, input.height, width)
}

/** Every channel by itself, 5x5. */
internal fun filterEachByFive(input: FeatureMap, layer: Layer): FeatureMap {
    val width = input.width
    val padded = Padded(input)
    val output = outputOf(layer, input.height * width)
    for (c in 0 until input.channels) {
        padded.load(c)
        for (y in 0 until input.height) for (dy in 0 until 5) {
            val at = (c * input.height + y) * width
            val row = padded.start(y) + (dy - 2) * padded.stride
            addRowOfFive(output, at, padded.values, row, layer.weights, c * 25 + dy * 5, width)
        }
    }
    return FeatureMap(output, input.channels, input.height, width)
}

/** Every channel by itself, 3x3 at every second pixel. */
internal fun filterEachHalved(input: FeatureMap, layer: Layer): FeatureMap {
    val height = input.height / 2
    val width = input.width / 2
    val padded = Padded(input)
    val output = outputOf(layer, height * width)
    for (c in 0 until input.channels) {
        padded.load(c)
        for (y in 0 until height) for (dy in 0 until 3) {
            val at = (c * height + y) * width
            val from = padded.start(y * 2) + (dy - 1) * padded.stride
            val p = layer.weights[c * 9 + dy * 3]
            val q = layer.weights[c * 9 + dy * 3 + 1]
            val r = layer.weights[c * 9 + dy * 3 + 2]
            for (x in 0 until width) {
                val s = from + x * 2
                output[at + x] += p * padded.values[s - 1] + q * padded.values[s] + r * padded.values[s + 1]
            }
        }
    }
    return FeatureMap(output, input.channels, height, width)
}

/** Adds a map to one of twice its size. */
internal fun addDoubled(small: FeatureMap, large: FeatureMap): FeatureMap {
    for (c in 0 until large.channels) for (y in 0 until large.height) {
        val at = (c * large.height + y) * large.width
        val from = (c * small.height + y / 2) * small.width
        for (x in 0 until large.width) large.values[at + x] += small.values[from + x / 2]
    }
    return large
}
