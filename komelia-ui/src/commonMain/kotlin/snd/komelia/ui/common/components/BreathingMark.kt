// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import snd.komelia.ui.platform.reducedMotion
import kotlin.math.PI
import kotlin.math.cos

/** One breath of the waiting mark: in and out. */
const val BREATH_MILLIS = 2800L

/** How still the mark stands when the device asks for no animations: clearly there, not at full strength. */
private const val STILL_LEVEL = 0.7f

/**
 * fork: the beat the waiting mark breathes to, shared by the mark and the words under it, so that the words change
 * at the low point of a breath ([breaths] counts them) and fade with the mark.
 */
@Stable
class Breath internal constructor() {
    /** 0 at the low point of a breath, 1 at the high point. */
    var level by mutableFloatStateOf(0f)
        internal set

    /** Breaths since the start (a new one starts at each low point). */
    var breaths by mutableIntStateOf(0)
        internal set
}

/**
 * A [Breath] that runs while [running]; it starts again from the low point when [restartKey] changes. With the
 * device asking for no animations the level stands still and the breaths are only counted.
 */
@Composable
fun rememberBreath(running: Boolean = true, restartKey: Any? = Unit): Breath {
    val breath = remember { Breath() }
    val still = reducedMotion()
    LaunchedEffect(running, restartKey, still) {
        breath.breaths = 0
        if (!running) {
            breath.level = STILL_LEVEL
            return@LaunchedEffect
        }
        if (still) {
            breath.level = STILL_LEVEL
            while (true) {
                delay(BREATH_MILLIS)
                breath.breaths += 1
            }
        }
        val start = withFrameMillis { it }
        while (true) {
            val elapsed = withFrameMillis { it } - start
            val count = (elapsed / BREATH_MILLIS).toInt()
            if (count != breath.breaths) breath.breaths = count
            val phase = (elapsed % BREATH_MILLIS).toFloat() / BREATH_MILLIS
            breath.level = ((1 - cos(2 * PI * phase)) / 2).toFloat()
        }
    }
    return breath
}

/**
 * fork: the Komalilly mark breathing (fading and growing a little) while the app waits for a server: the large one
 * on the waiting screen, the small one beside Home's title while it refreshes.
 */
@Composable
fun BreathingMark(
    breath: Breath,
    size: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Icon(
        painterResource(Res.drawable.komalilly_mark),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier
            .size(size)
            // read while drawing only: the mark is drawn again each frame, nothing around it is laid out again
            .graphicsLayer {
                val level = breath.level
                alpha = 0.35f + 0.65f * level
                scaleX = 0.92f + 0.08f * level
                scaleY = scaleX
            },
    )
}

/** A breath that stands still at [level]: the bud where it stopped (faint by default). */
fun stillBreath(level: Float = 0.3f): Breath = Breath().also { it.level = level }
