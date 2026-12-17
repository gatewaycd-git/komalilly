// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// The parameters are used inside the js("...") code, which the linter can't see.
@file:Suppress("UnusedParameter")

package snd.komelia

import io.ktor.http.Url
import org.w3c.dom.url.URL

actual fun codepointsCount(string: String): Long = jsCodepoints(string).toLong()

actual fun Float.formatDecimal(numberOfDecimals: Int) = toFixed(this, numberOfDecimals)

actual fun Double.formatDecimal(numberOfDecimals: Int) = toFixed(this, numberOfDecimals)

actual fun Url.resolve(childUrl: String): Url {
    val jsUrl = URL(childUrl, this.toString())
    return Url(jsUrl.toString())
}

private fun jsCodepoints(s: String): Int = js("{ return Array.from(s).length; }")
private fun toFixed(x: Float, num: Int): String = js("x.toFixed(num)")
private fun toFixed(x: Double, num: Int): String = js("x.toFixed(num)")

actual inline fun <T> lockedOn(lock: Any, block: () -> T): T = block()
