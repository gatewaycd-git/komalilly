// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import snd.komelia.image.processing.CropBordersStep
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

/** Crop borders, with what the picture library says of a page's borders. */
class BlankPageCropTest {
    private val cutOut = mutableListOf<ImageRect>()

    private fun crop(content: ImageRect): KomeliaImage? {
        val page = Proxy.newProxyInstance(
            KomeliaImage::class.java.classLoader, arrayOf(KomeliaImage::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "findTrim" -> content
                "extractArea" -> proxy.also { cutOut += args[0] as ImageRect }
                else -> error(method.name)
            }
        } as KomeliaImage
        return runBlocking { CropBordersStep(MutableStateFlow(true)).process(ReaderImage.PageId("b", 1), page) }
    }

    /** Border all over: the library finds nothing inside, and nothing can't be cut out. It was an error page. */
    @Test
    fun aBlankPageStaysAsItIs() {
        assertEquals(null, crop(ImageRect(0, 0, 0, 0)))
        assertEquals(emptyList(), cutOut)
    }

    @Test
    fun anOrdinaryPageIsCropped() {
        crop(ImageRect(100, 100, 500, 800))
        assertEquals(listOf(ImageRect(100, 100, 500, 800)), cutOut)
    }
}
