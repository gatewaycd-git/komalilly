// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.image.KomeliaImageDecoder

/**
 * Makes covers with the app's own image decoder (the one the readers use), so every page format the readers show
 * gets a cover: shrunk to fit [maxWidth] x [maxHeight], then saved as a JPEG by the platform.
 */
class DecoderCoverMaker(
    private val decoder: KomeliaImageDecoder,
    private val maxWidth: Int = 400,
    private val maxHeight: Int = 600,
) : LocalCoverMaker {
    override suspend fun make(pageImage: ByteArray): LocalCover? =
        decoder.decodeAndResize(pageImage, maxWidth, maxHeight, crop = false, nPages = 1).use { image ->
            val pixels = image.getBytes()
            encodeCoverJpeg(pixels, image.width, image.height, image.bands)
                ?.let { LocalCover(it, "image/jpeg", image.width, image.height) }
        }
}

/** Raw pixels (1 band grey or 4 bands RGBA, row by row) as a JPEG; null where the platform can't. */
internal expect fun encodeCoverJpeg(pixels: ByteArray, width: Int, height: Int, bands: Int): ByteArray?
