// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test

/**
 * Upstream #137: "Show more" on a long tag list in the filter menu crashed the app ("Can't represent a width of
 * 1258396"). A dropdown menu measures its content at its natural width, and a row of 500 chips is naturally as wide
 * as all of them side by side.
 */
@OptIn(ExperimentalTestApi::class)
class TagsRowTest {
    private val tags = (1..500).map { "A rather long tag name number $it" }

    @Test
    fun aLongTagListExpandsInsideAMenu() = runComposeUiTest {
        setContent {
            // a phone's screen density, and what a dropdown menu does with its content (natural width, scrolling)
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                Column(Modifier.width(IntrinsicSize.Max).verticalScroll(rememberScrollState())) {
                    TagsRow(tags, includeTags = emptyList(), excludeTags = emptyList(), onTagSelect = {})
                }
            }
        }
        onNodeWithText("Show more").performScrollTo().performClick()
        // measuring the expanded list threw before
        waitForIdle()
        onNodeWithText("Show less").assertExists()
    }
}
