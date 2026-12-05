// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.BudOnScreen
import snd.komelia.ui.common.components.StartupMark

private const val BUD_OUT_MILLIS = 250
private const val PAGE_IN_DELAY_MILLIS = 100
private const val PAGE_IN_MILLIS = 300

/**
 * A page that comes after the big bud (the welcome page on the first open, Home after the start): it fades in over
 * the bud as the bud fades out, a quarter of a second (it replaced the bud in one frame). Coming any other way (Back
 * from the form, a tab) it shows at once.
 */
@Composable
fun FadeInFromBud(content: @Composable () -> Unit) {
    val fromBud = remember { BudOnScreen.nowOrJustGone() }
    if (!fromBud) {
        content()
        return
    }
    val bud = remember { Animatable(1f) }
    val page = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { bud.animateTo(0f, tween(BUD_OUT_MILLIS, easing = LinearEasing)) }
        page.animateTo(1f, tween(PAGE_IN_MILLIS, delayMillis = PAGE_IN_DELAY_MILLIS, easing = LinearEasing))
    }
    Box(Modifier.fillMaxSize()) {
        if (bud.value > 0f) {
            StartupMark(
                contentDescription = stringResource(Res.string.startup_waiting),
                modifier = Modifier.graphicsLayer { alpha = bud.value },
            )
        }
        // centred, as the sign-in screen places its pages
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = page.value }, contentAlignment = Alignment.Center) {
            content()
        }
    }
}
