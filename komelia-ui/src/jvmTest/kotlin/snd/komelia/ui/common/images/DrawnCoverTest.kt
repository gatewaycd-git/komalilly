// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.images

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import snd.komelia.ui.Theme
import snd.komelia.ui.theme.TextScale
import snd.komelia.ui.theme.headingFontFamily
import snd.komelia.ui.theme.scaledTypography
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** fork (19 Dec): a book or series with no picture gets a drawn cover, with its title where there is room. */
@OptIn(ExperimentalTestApi::class)
class DrawnCoverTest {
    private fun picture(name: String) = File("build/test-pictures").apply { mkdirs() }.resolve(name)

    private fun drawn(width: Dp, title: String?, picture: String, check: ComposeUiTest.() -> Unit) =
        runComposeUiTest {
            setContent {
                // as the app draws it: the default Komalilly colours and heading typeface
                MaterialTheme(
                    colorScheme = Theme.DEFAULT.colorScheme,
                    typography = scaledTypography(TextScale(1f, 1f), headingFontFamily()),
                ) {
                    val cover = Modifier.size(width, width / 0.703f)
                    Box(cover) { DrawnCover(title, cover) }
                }
            }
            ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", picture(picture))
            check()
        }

    @Test
    fun aLargeCoverShowsTheTitle() = drawn(220.dp, "Garden Notes", "cover-large.png") {
        onNodeWithText("Garden Notes").assertExists()
    }

    @Test
    fun aCardSizedCoverShowsTheTitle() = drawn(150.dp, LONG_TITLE, "cover-card.png") {
        onNodeWithText("The Quiet Wing", substring = true).assertExists()
    }

    @Test
    fun aSmallCoverHasTheBudOnly() = drawn(44.dp, "Garden Notes", "cover-small.png") {
        onNodeWithText("Garden Notes").assertDoesNotExist()
    }

    @Test
    fun aPictureThatCannotBeHadIsDrawnInstead() = runComposeUiTest {
        setContent {
            ThumbnailImage(
                data = "komalilly-test-no-such-scheme://cover",
                cacheKey = "no-cover",
                modifier = Modifier.size(220.dp, 313.dp),
                drawnTitle = "Garden Notes",
                drawWhenMissing = true,
            )
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodes(hasText("Garden Notes")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val LONG_TITLE = "The Quiet Wing: A Very Long Title of a Book"
    }
}
