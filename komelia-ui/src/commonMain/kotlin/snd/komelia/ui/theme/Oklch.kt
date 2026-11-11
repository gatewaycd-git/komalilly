// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A colour in OKLCH: perceptual lightness [l] (0..1), chroma [c] and hue [h] in degrees.
 * Used to derive a whole theme from one accent: lightness steps look even, and changing lightness keeps the hue.
 */
data class Oklch(val l: Double, val c: Double, val h: Double) {

    /** To sRGB, reducing chroma until the colour fits (so bright accents stay in gamut instead of clipping). */
    fun toColor(alpha: Float = 1f): Color {
        val lc = l.coerceIn(0.0, 1.0)
        var rgb = toLinear(lc, c, h)
        if (!inGamut(rgb)) {
            var lo = 0.0
            var hi = c
            repeat(20) {
                val mid = (lo + hi) / 2
                if (inGamut(toLinear(lc, mid, h))) lo = mid else hi = mid
            }
            rgb = toLinear(lc, lo, h)
        }
        return Color(
            red = gamma(rgb[0]).toFloat(),
            green = gamma(rgb[1]).toFloat(),
            blue = gamma(rgb[2]).toFloat(),
            alpha = alpha
        )
    }

    companion object {
        fun from(color: Color): Oklch {
            val r = linear(color.red.toDouble())
            val g = linear(color.green.toDouble())
            val b = linear(color.blue.toDouble())
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val ll = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
            val aa = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            val hue = (atan2(bb, aa) * 180 / PI + 360) % 360
            return Oklch(ll, sqrt(aa * aa + bb * bb), hue)
        }

        private fun toLinear(l: Double, c: Double, h: Double): DoubleArray {
            val a = c * cos(h * PI / 180)
            val b = c * sin(h * PI / 180)
            val l3 = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
            val m3 = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
            val s3 = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
            return doubleArrayOf(
                4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
                -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
                -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
            )
        }

        private fun inGamut(rgb: DoubleArray) = rgb.all { it >= -0.0005 && it <= 1.0005 }
        private fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        private fun gamma(c: Double): Double {
            val v = c.coerceIn(0.0, 1.0)
            return if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055
        }
    }
}

/** WCAG relative luminance. */
fun Color.relativeLuminance(): Double {
    fun lin(c: Float) = c.toDouble().let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * lin(red) + 0.7152 * lin(green) + 0.0722 * lin(blue)
}

/** WCAG contrast ratio between two colours (1..21). */
fun contrast(a: Color, b: Color): Double {
    val la = a.relativeLuminance()
    val lb = b.relativeLuminance()
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

private val nearBlack = Color(0xFF111111)

/** Black or white text, whichever reads better on [background]. */
fun readableOn(background: Color): Color =
    if (contrast(background, Color.White) >= contrast(background, nearBlack)) Color.White else nearBlack

/** 0xAARRGGBB stored in settings. */
fun Long.toArgbColor(): Color = Color(this.toInt())

fun Color.toArgbLong(): Long {
    fun ch(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toLong()
    return (ch(alpha) shl 24) or (ch(red) shl 16) or (ch(green) shl 8) or ch(blue)
}
