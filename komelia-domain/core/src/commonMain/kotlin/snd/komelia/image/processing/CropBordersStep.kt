// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image.processing

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import snd.komelia.image.KomeliaImage
import snd.komelia.image.ReaderImage
import kotlin.time.measureTimedValue

private val logger = KotlinLogging.logger("snd.komelia.image.processing.CropBordersStep")

class CropBordersStep(
    private val enabled: StateFlow<Boolean>
) : ProcessingStep {
    override suspend fun process(pageId: ReaderImage.PageId, image: KomeliaImage): KomeliaImage? {
        if (!enabled.value) return null
        val result = measureTimedValue {
            val trim = image.findTrim()
            // fork (24 Dec): a blank page is border all over: it stays as it is (nothing can't be cut out of it)
            if (trim.width <= 0 || trim.height <= 0) return null
            image.extractArea(trim)
        }
        logger.info { "page ${pageId.pageNumber} completed border crop in ${result.duration}" }
        return result.value
    }

    override suspend fun addChangeListener(callback: () -> Unit) {
        enabled.drop(1).collect { callback() }
    }
}