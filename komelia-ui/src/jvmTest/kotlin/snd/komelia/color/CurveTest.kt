// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.color

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The colour curves' lookup tables, pinned to what the curve code gave before it was restructured (recorded from the
 * old code on 21 November 2026). Lives in the UI module's tests because drawing the curve needs Skia.
 */
class CurveTest {
    private fun table(vararg points: Pair<Float, Float>, type: CurvePointType = CurvePointType.SMOOTH): List<Int> {
        val curve = Curve(points.map { (x, y) -> CurvePoint(x, y, type) })
        val lut = checkNotNull(runBlocking { curve.lookupTable.first() })
        return lut.map { it.toInt() }
    }

    private fun assertTable(expectedHash: Int, expectedStart: List<Int>, actual: List<Int>) {
        assertEquals(256, actual.size)
        assertEquals(expectedStart, actual.take(8))
        assertEquals(expectedHash, actual.joinToString(",").hashCode())
    }

    @Test
    fun aStraightDarkerLine() {
        assertTable(1012098637, listOf(0, 1, 2, 2, 3, 4, 5, 6), table(0f to 0f, 1f to 0.8f))
    }

    @Test
    fun anSCurve() {
        assertTable(
            -920019089,
            listOf(0, 0, 1, 1, 1, 2, 2, 2),
            table(0f to 0f, 0.25f to 0.15f, 0.75f to 0.85f, 1f to 1f),
        )
    }

    @Test
    fun oneMiddlePoint() {
        assertTable(887452037, listOf(26, 27, 28, 30, 31, 32, 34, 35), table(0f to 0.1f, 0.5f to 0.7f, 1f to 0.9f))
    }

    @Test
    fun cornerPoints() {
        assertTable(
            -441119965,
            listOf(0, 2, 4, 6, 8, 10, 12, 14),
            table(0f to 0f, 0.3f to 0.6f, 0.6f to 0.2f, 1f to 1f, type = CurvePointType.CORNER),
        )
    }

    @Test
    fun theUntouchedCurveNeedsNoTable() {
        val curve = Curve(listOf(CurvePoint(0f, 0f, CurvePointType.SMOOTH), CurvePoint(1f, 1f, CurvePointType.SMOOTH)))
        assertNull(runBlocking { curve.lookupTable.first() })
    }
}
