// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import snd.komelia.ui.reader.image.common.textColorOn
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Finished", "There's no next book" and the like stand on the reader's background, black also in light themes. */
class ReaderTextColorTest {
    @Test
    fun whiteOnTheBlackReader() = assertEquals(Color.White, textColorOn(Color.Black))

    @Test
    fun readableOnAnyBackground() {
        for (grey in 0..255 step 15) {
            val background = Color(grey, grey, grey)
            val difference = abs(textColorOn(background).luminance() - background.luminance())
            assertTrue(difference > 0.45f, "hard to read on $grey")
        }
    }
}
