// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.ktor.http.Url

expect fun codepointsCount(string: String): Long
expect fun Float.formatDecimal(numberOfDecimals: Int): String
expect fun Double.formatDecimal(numberOfDecimals: Int): String
expect fun Url.resolve(childUrl: String): Url
