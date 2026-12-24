// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.AlphabetStripStyle
import snd.komelia.ui.LocalAlphabetStripStyle
import snd.komelia.ui.common.itemlist.AlphabetJump
import snd.komelia.ui.common.itemlist.AlphabetStrip
import snd.komelia.ui.common.itemlist.uncountedLetters
import kotlin.test.Test
import kotlin.test.assertEquals

/** Browse's letter strip: a tap on a letter goes to that letter, however low the strip is (24 Dec, phone sideways). */
@OptIn(ExperimentalTestApi::class)
class AlphabetStripTest {
    private val names = uncountedLetters(descending = false).map { it.first }
    private var height by mutableStateOf(700)
    private var askedFor: Int? = null

    private fun ComposeUiTest.show(style: AlphabetStripStyle, density: Float) = setContent {
        CompositionLocalProvider(LocalDensity provides Density(density), LocalAlphabetStripStyle provides style) {
            MaterialTheme {
                Box(Modifier.size(200.dp, height.dp)) {
                    val load: suspend (Int) -> Int = { index -> index.also { askedFor = it } }
                    // one item to a letter, so what is asked for tells the letter
                    val letters = names.mapIndexed { i, letter -> letter to i }
                    AlphabetStrip(AlphabetJump(letters, load), LazyGridState(), itemsBefore = 0)
                }
            }
        }
    }

    /** Taps the middle of every letter drawn as one (some are dots where it is low), and tells which came instead. */
    private fun ComposeUiTest.wrongOnes(): List<String> {
        waitForIdle()
        val strip = onNodeWithContentDescription("A to Z")
        val top = strip.fetchSemanticsNode().positionInRoot
        val drawn = names.mapNotNull { letter ->
            onAllNodes(hasText(letter.toString())).fetchSemanticsNodes().firstOrNull()?.let { letter to it }
        }
        check(drawn.size >= names.size / 2) { "only ${drawn.size} letters at $height dp" }
        return drawn.mapNotNull { (letter, node) ->
            askedFor = null
            val middle = node.positionInRoot - top + Offset(node.size.width / 2f, node.size.height / 2f)
            strip.performTouchInput { click(middle) }
            waitForIdle()
            val got = askedFor?.let { names[it] }
            if (got == letter) null else "$height dp: $letter went to $got"
        }
    }

    private fun everyLetter(style: AlphabetStripStyle, density: Float) = runComposeUiTest {
        show(style, density)
        val wrong = (240..700 step 20).flatMap { height = it; wrongOnes() }
        assertEquals(emptyList(), wrong)
    }

    @Test
    fun `every letter of the pill goes to itself`() = everyLetter(AlphabetStripStyle.PILL, 1f)

    @Test
    fun `every letter of the pill goes to itself on a phone's screen`() = everyLetter(AlphabetStripStyle.PILL, 2.625f)

    @Test
    fun `every letter of the thumb goes to itself`() = everyLetter(AlphabetStripStyle.THUMB, 1f)

    @Test
    fun `every letter of the thumb goes to itself on a phone's screen`() = everyLetter(AlphabetStripStyle.THUMB, 2.625f)
}
