// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.color

import androidx.compose.ui.graphics.Path
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import snd.komelia.color.CurvePointType.CORNER
import snd.komelia.color.CurvePointType.SMOOTH
import kotlin.math.roundToInt

class Curve(initialPoints: List<CurvePoint> = defaultPoints) {
    private val _points = MutableStateFlow(initialPoints)
    private val curveState = _points.map { createCurve(it) }
    val points = _points.asStateFlow()
    val path = curveState.map { it.path }
    val lookupTable = curveState.map { calculateLookupTable(it.samples) }

    fun getPoint(index: Int): CurvePoint? {
        return _points.value.getOrNull(index)
    }

    fun addPoint(point: CurvePoint) {
        _points.update { it.toMutableList().apply { add(point) } }
    }

    fun addPoint(index: Int, point: CurvePoint) {
        _points.update { it.toMutableList().apply { add(index, point) } }
    }

    fun updatePoint(index: Int, point: CurvePoint) {
        _points.update { it.toMutableList().apply { set(index, point) } }
    }

    fun updatePointType(index: Int, type: CurvePointType) {
        _points.update {
            it.toMutableList().apply {
                getOrNull(index)?.let { set(index, it.copy(type = type)) }
            }
        }
    }

    fun removePoint(index: Int) {
        _points.update { it.toMutableList().apply { removeAt(index) } }
    }

    fun resetPoints() {
        _points.value = listOf(CurvePoint(0f, 0f, SMOOTH), CurvePoint(1f, 1f, SMOOTH))
    }

    fun setPoints(points: List<CurvePoint>) {
        _points.value = points
    }

    private fun calculateLookupTable(samples: FloatArray): UByteArray? {
        val points = _points.value
        // a straight line from (0, 0) to (1, 1) leaves every value as it is: no lookup table needed
        if (points.size == 2) {
            val startsAtZero = points[0].x == 0.0f && points[0].y == 0.0f
            val endsAtOne = points[1].x == 1.0f && points[1].y == 1.0f
            if (startsAtZero && endsAtOne) return null
        }
        val lut = UByteArray(samples.size)
        for ((index, sample) in samples.withIndex()) {
            lut[index] = (sample * (samples.size - 1)).roundToInt().toUByte()
        }
        return lut
    }

    private fun createCurve(points: List<CurvePoint>): CurveState {
        val state = CurveState()
        val sampleCount = state.sampleCount
        val samples = state.samples
        val path = state.path
        if (points.isEmpty()) return state

        points.first().let {
            val boundary = (it.x * (sampleCount - 1)).roundToInt()
            for (i in 0 until boundary) {
                samples[i] = it.y
            }
        }
        points.last().let {
            val boundary = (it.x * (sampleCount - 1)).roundToInt()
            for (i in boundary until sampleCount) {
                samples[i] = it.y
            }
        }

        var start: CurvePoint = points.first()
        if (start.x != 0f) {
            path.moveTo(0f, start.y)
            path.lineTo(start.x, start.y)
        } else {
            path.moveTo(start.x, start.y)
        }
        val remainingPoints = points.drop(1)

        var previous: CurvePoint? = null
        var next: CurvePoint?
        for ((index, currentPoint) in remainingPoints.withIndex()) {

            if (start.type == CORNER) {
                previous = start
            }

            if (currentPoint.type == CORNER) {
                next = currentPoint
            } else {
                next = remainingPoints.getOrNull(index + 1)
            }

            state.addCurve(
                CurvePointsWindow(
                    start = start,
                    end = currentPoint,
                    previous = previous,
                    next = next
                )
            )
            previous = start
            start = currentPoint
        }
        for (point in points) {
            val index = (point.x * (sampleCount - 1)).roundToInt()
            samples[index] = point.y
        }
        points.lastOrNull()?.let { last ->
            if (last.x < 1.0f) {
                path.lineTo(1f, last.y)
            }
        }
        return state
    }


    private class CurveState(
        val sampleCount: Int = 256,
        val samples: FloatArray = FloatArray(sampleCount),
        val path: Path = Path()
    ) {
        // fork: split into controlHeights / addSamples (was one long function; same arithmetic)
        fun addCurve(points: CurvePointsWindow) {
            val (y1, y2) = controlHeights(points)
            if (points.previous == null && points.next == null) {
                path.lineTo(points.end.x, points.end.y)
            } else {
                // the control points sit at a third and two thirds of the way from start to end
                val x1 = 2.0f / 3.0f * points.start.x + 1.0f / 3.0f * points.end.x
                val x2 = 1.0f / 3.0f * points.start.x + 2.0f / 3.0f * points.end.x
                path.cubicTo(x1, y1, x2, y2, points.end.x, points.end.y)
            }
            addSamples(points, y1, y2)
        }

        /**
         * The heights of the segment's two control points: a straight line without neighbours, otherwise following
         * the slope towards the neighbouring points so the curve runs smoothly through them.
         */
        private fun controlHeights(points: CurvePointsWindow): Pair<Float, Float> {
            val dx = points.end.x - points.start.x
            val dy = points.end.y - points.start.y
            val x0 = points.start.x
            val y0 = points.start.y
            val x3 = points.end.x
            val y3 = points.end.y
            val previous = points.previous
            val next = points.next

            return when {
                previous != null && next != null -> {
                    val slope1 = (y3 - previous.y) / (x3 - previous.x)
                    val slope2 = (next.y - y0) / (next.x - x0)
                    Pair(y0 + slope1 * dx / 3.0f, y3 - slope2 * dx / 3.0f)
                }

                // the last segment
                previous != null -> {
                    val slope = (y3 - previous.y) / (x3 - previous.x)
                    val y1 = y0 + slope * dx / 3.0f
                    Pair(y1, y3 + (y1 - y3) / 2.0f)
                }

                // the first segment
                next != null -> {
                    val slope = (next.y - y0) / (next.x - x0)
                    val y2 = y3 - slope * dx / 3.0f
                    Pair(y0 + (y2 - y0) / 2.0f, y2)
                }

                // the only segment: a straight line
                else -> Pair(y0 + dy / 3.0f, y0 + dy * 2.0f / 3.0f)
            }
        }

        /** The curve's height at each sample point between start and end (a cubic Bezier in t). */
        private fun addSamples(points: CurvePointsWindow, y1: Float, y2: Float) {
            val dx = points.end.x - points.start.x
            val x0 = points.start.x
            val y0 = points.start.y
            val y3 = points.end.y
            for (i in 0..(dx * (sampleCount - 1)).roundToInt()) {
                val t = i / dx / (sampleCount - 1).toFloat()
                val y = y0 * (1 - t) * (1 - t) * (1 - t) +
                    3 * y1 * (1 - t) * (1 - t) * t +
                    3 * y2 * (1 - t) * t * t +
                    y3 * t * t * t

                val index = i + (x0 * (sampleCount - 1)).roundToInt()
                if (index < sampleCount) {
                    samples[index] = y.coerceIn(0.0f, 1.0f)
                }
            }
        }
    }

    private data class CurvePointsWindow(
        val start: CurvePoint,
        val end: CurvePoint,
        val previous: CurvePoint? = null,
        val next: CurvePoint? = null,
    )
}
