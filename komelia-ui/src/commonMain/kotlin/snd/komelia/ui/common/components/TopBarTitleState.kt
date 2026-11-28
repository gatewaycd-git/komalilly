// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.platform.WindowSizeClass.COMPACT

/**
 * On phones a series or book page names itself once: the big heading beside the cover. The top bar's title stays
 * hidden while that heading is on screen and fades in once it has scrolled up under the bar. Wider screens always
 * show both.
 */
@Stable
class TopBarTitleState {
    internal var barBottom by mutableFloatStateOf(0f)
    internal var headingBottom by mutableFloatStateOf(Float.MAX_VALUE)

    /** The heading has gone up under the bar (or out of the list altogether). */
    val headingGone: Boolean get() = headingBottom <= barBottom
}

@Composable
fun rememberTopBarTitleState() = remember { TopBarTitleState() }

/** The page's state, provided around its top bar and content; none: nothing hides. */
val LocalTopBarTitle = compositionLocalOf<TopBarTitleState?> { null }

/** The heading's modifier for the page's state, if any. */
@Composable
fun Modifier.pageHeading(): Modifier = LocalTopBarTitle.current?.let { pageHeading(it) } ?: this


/** The top bar title's modifier for the page's state, if any. */
@Composable
fun Modifier.topBarTitle(): Modifier = LocalTopBarTitle.current?.let { topBarTitle(it) } ?: this

/** fork: the phone size of a series or book page's heading: a step smaller than the headline. */
@Composable
fun phoneHeadingStyle() = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp)

/** On the top bar: where it ends (no state: nothing). */
fun Modifier.topBar(state: TopBarTitleState?): Modifier =
    if (state == null) this else this.onGloballyPositioned { state.barBottom = it.positionInRoot().y + it.size.height }

/** On the page's big heading: where it ends; leaving the screen's list counts as gone. */
@Composable
fun Modifier.pageHeading(state: TopBarTitleState): Modifier {
    DisposableEffect(state) { onDispose { state.headingBottom = Float.NEGATIVE_INFINITY } }
    return this.onGloballyPositioned { state.headingBottom = it.positionInRoot().y + it.size.height }
}

/** On the top bar's title: faded out on phones while the heading is on screen (its space kept, so nothing moves). */
@Composable
fun Modifier.topBarTitle(state: TopBarTitleState): Modifier {
    val phone = LocalWindowWidth.current == COMPACT
    val shown by animateFloatAsState(if (!phone || state.headingGone) 1f else 0f)
    return this.alpha(shown)
}
