// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.ktor.http.Url

expect fun codepointsCount(string: String): Long
expect fun Float.formatDecimal(numberOfDecimals: Int): String
expect fun Double.formatDecimal(numberOfDecimals: Int): String
expect fun Url.resolve(childUrl: String): Url

/**
 * fork: runs [block] holding [lock], so two threads don't do it at once. The web app has one thread and no locks, so
 * there it just runs (`@Synchronized` can't be used in shared code: the web build refuses it).
 */
expect inline fun <T> lockedOn(lock: Any, block: () -> T): T
