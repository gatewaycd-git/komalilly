// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.coil

import coil3.Image

internal actual fun processorCount(): Int = Runtime.getRuntime().availableProcessors()

internal actual suspend fun decodeCoverByPlatform(
    encoded: ByteArray,
    width: Int,
    height: Int,
    crop: Boolean,
): Image? = null
