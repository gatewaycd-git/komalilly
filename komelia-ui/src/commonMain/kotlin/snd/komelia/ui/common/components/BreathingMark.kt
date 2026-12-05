// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_splash_mark
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import snd.komelia.ui.platform.reducedMotion
import kotlin.math.PI
import kotlin.math.cos

/** One breath of the waiting mark: in and out. */
const val BREATH_MILLIS = 4200L

/**
 * The size Android's splash draws the launcher icon at; [Res.drawable.komalilly_splash_mark] at this size, centred,
 * covers the splash's bud exactly.
 */
val SPLASH_MARK_SIZE = 240.dp

/** Longest the start-up bud hands its breath on to the waiting screen; later, that one starts its own. */
private const val HANDOVER_MILLIS = BREATH_MILLIS * 3

/**
 * fork: when the start-up bud began breathing, so the waiting screen's bud carries on the same breath instead of
 * starting over (one bud, from the splash to the app). Taken once.
 */
internal object StartupBreathClock {
    private var startFrame: Long? = null

    fun startedAt(frame: Long): Long = startFrame ?: frame.also { startFrame = it }

    /** The start, if the start-up bud began it a moment ago; cleared, so a later wait starts fresh. */
    fun take(frame: Long): Long? = startFrame.also { startFrame = null }?.takeIf { frame - it < HANDOVER_MILLIS }
}

/** Where a [Breath] starts: fresh, or carrying on the start-up bud's. */
enum class BreathStart { FRESH, STARTUP, CARRY_ON_STARTUP }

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
 * A [Breath] that runs while [running]; it starts again when [restartKey] changes, from the low point, or from the
 * high point with [startHigh] (as the splash left the bud). With the device asking for no animations the level stands
 * still and the breaths are only counted. [start]: the start-up bud's own breath, or carrying it on.
 */
@Composable
fun rememberBreath(
    running: Boolean = true,
    restartKey: Any? = Unit,
    startHigh: Boolean = false,
    start: BreathStart = BreathStart.FRESH,
): Breath {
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
        val first = withFrameMillis { it }
        val began = when (start) {
            BreathStart.FRESH -> first
            BreathStart.STARTUP -> StartupBreathClock.startedAt(first)
            BreathStart.CARRY_ON_STARTUP -> StartupBreathClock.take(first) ?: first
        }
        // from the high point: half a breath in, and the first low point counts the first breath
        val offset = if (startHigh) BREATH_MILLIS / 2 else 0L
        while (true) {
            val elapsed = withFrameMillis { it } - began + offset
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
    drawing: DrawableResource = Res.drawable.komalilly_mark,
) {
    Icon(
        painterResource(drawing),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size).breathing(breath),
    )
}

/**
 * Fades with the breath, never changing size (growing and shrinking was jarring). Read while drawing only: the mark
 * is drawn again each frame, nothing around it is laid out again.
 */
private fun Modifier.breathing(breath: Breath): Modifier = graphicsLayer { alpha = 0.45f + 0.55f * breath.level }

/**
 * fork: the splash's own icon as it closed, kept by the Android app: a mask (the bud opaque, the rest clear), and how
 * far its centre was from the window's centre, in pixels. None on the other platforms, or before Android 12.
 */
class SplashIcon(val mask: ImageBitmap, val fromCentreX: Int, val fromCentreY: Int)

object SplashIconHolder {
    var icon: SplashIcon? by mutableStateOf(null)
}

/**
 * fork: the splash's bud, in the app's colour, breathing: the splash's own pixels in their place where Android kept
 * them (one bud from the splash into the app), else the app's drawing of it at the splash's size. [onWindow]: placed
 * where the splash had it; false, it is only drawn at that size (its place is the caller's, see [splashBudCentre]).
 */
@Composable
fun SplashBud(breath: Breath, contentDescription: String?, modifier: Modifier = Modifier, onWindow: Boolean = true) {
    val icon = SplashIconHolder.icon
    if (icon == null) {
        BreathingMark(
            breath = breath,
            size = SPLASH_MARK_SIZE,
            contentDescription = contentDescription,
            drawing = Res.drawable.komalilly_splash_mark,
            modifier = if (onWindow) modifier.centredOnWindow() else modifier,
        )
        return
    }
    val size = with(LocalDensity.current) { DpSize(icon.mask.width.toDp(), icon.mask.height.toDp()) }
    Image(
        bitmap = icon.mask,
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
        modifier = (if (onWindow) modifier.size(size).centredOnWindow() else modifier.size(size))
            .offset { IntOffset(icon.fromCentreX, if (onWindow) icon.fromCentreY else 0) }
            .breathing(breath),
    )
}

/** The splash bud's height, and how far its centre is below the window's centre (for a caller placing it). */
@Composable
fun splashBudCentre(): Pair<Dp, Dp> {
    val icon = SplashIconHolder.icon ?: return SPLASH_MARK_SIZE to 0.dp
    return with(LocalDensity.current) { icon.mask.height.toDp() to icon.fromCentreY.toDp() }
}

/**
 * fork: the app setting itself up at start: the splash's bud, in its place, turned to the app's colour and breathing
 * from where the splash left it. The waiting screen, if the server is slow, carries on the same breath.
 */
@Composable
fun StartupMark(contentDescription: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        SplashBud(
            breath = rememberBreath(startHigh = true, start = BreathStart.STARTUP),
            contentDescription = contentDescription,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/**
 * fork: moves what is centred in its box to the centre of the whole window, where the splash put its icon, whatever
 * bars are above or below the box (a box below the status bar is centred lower than the splash's bud).
 */
fun Modifier.centredOnWindow(): Modifier = composed {
    val window = LocalWindowInfo.current.containerSize
    var shift by remember { mutableStateOf(IntOffset.Zero) }
    this
        // where the box puts it, before the shift (the shift is applied inside, so it doesn't move what's measured)
        .onPlaced { placed ->
            if (window.width == 0 || window.height == 0) return@onPlaced
            val at = placed.positionInWindow()
            val wanted = IntOffset(
                (window.width - placed.size.width) / 2 - at.x.toInt(),
                (window.height - placed.size.height) / 2 - at.y.toInt(),
            )
            if (wanted != shift) shift = wanted
        }
        .offset { shift }
}

/** A breath that stands still at [level]: the bud where it stopped (faint by default). */
fun stillBreath(level: Float = 0.3f): Breath = Breath().also { it.level = level }
