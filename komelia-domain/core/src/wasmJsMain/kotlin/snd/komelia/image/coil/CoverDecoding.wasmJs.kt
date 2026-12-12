// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import coil3.Image

/** The browser does not say; covers are decoded in its own worker, away from the screen. */
private const val WEB_PROCESSORS = 8

internal actual fun processorCount(): Int = WEB_PROCESSORS

internal actual suspend fun decodeCoverByPlatform(
    encoded: ByteArray,
    width: Int,
    height: Int,
    crop: Boolean,
): Image? = null
