// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_other_account
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_read_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_unreachable_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_details_text
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_network
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_reopen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.BREATH_MILLIS
import snd.komelia.ui.common.components.Breath
import snd.komelia.ui.common.components.BreathStart
import snd.komelia.ui.common.components.SplashBud
import snd.komelia.ui.common.components.splashBudCentre
import snd.komelia.ui.common.components.centredOnWindow
import snd.komelia.ui.common.components.BreathingMark
import snd.komelia.ui.common.components.rememberBreath
import snd.komelia.ui.common.components.stillBreath

/**
 * fork: the app's first wait for the server, when nothing is kept from the last time to open with (the first start,
 * or after the data was cleared). The lily bud takes over from the splash in its place and breathes, with a few
 * words under it that change at the low point of a breath. At about 35 s it says it can't reach the server, with what
 * to try; the server is still asked meanwhile, and an answer opens the app as usual. Try again starts over.
 *
 * [attempt] changes with each Try again (the wait starts over); [onOtherAccount] leaves for the sign-in form.
 */
@Composable
fun StartupWaitingContent(
    serverUrl: String,
    attempt: Int,
    canReadDownloads: Boolean,
    onTryAgain: () -> Unit,
    onReadDownloads: () -> Unit,
    onOtherAccount: () -> Unit,
) {
    // the start-up bud's breath carries on (one bud from the splash); Try again starts a fresh one
    val breath = rememberBreath(
        running = true,
        restartKey = attempt,
        startHigh = true,
        start = if (attempt == 0) BreathStart.CARRY_ON_STARTUP else BreathStart.FRESH,
    )
    val stage = WaitStage.after(breath.breaths)

    // where this screen starts in the window: the bud is centred on the window, as the splash's was
    var topInWindow by remember { mutableStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize().onPlaced { topInWindow = it.positionInWindow().y }) {
        // the splash's bud, its size and place, in any orientation; only a screen too low for it and the words gets
        // a small one
        val (splashHeight, splashBelowCentre) = splashBudCentre()
        val low = maxHeight < splashHeight * 2
        val mark = if (low) {
            WaitingMark(112.dp, splash = false, wordsBelow = 88.dp)
        } else {
            // the words' middle a little below the picture (the stem ends just above its lower edge)
            WaitingMark(splashHeight, splash = true, wordsBelow = splashBelowCentre + splashHeight / 2 + 20.dp)
        }
        if (stage != WaitStage.CANT_REACH) {
            if (mark.splash) {
                SplashBud(
                    breath = breath,
                    contentDescription = stringResource(Res.string.startup_waiting),
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                BreathingMark(
                    breath = breath,
                    size = mark.size,
                    contentDescription = stringResource(Res.string.startup_waiting),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Column(
                modifier = Modifier.align(Alignment.Center).centredOnWindow().offset(y = mark.wordsBelow),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(checkNotNull(stage.words)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = wordsAlpha(breath) },
                )
            }
            // still waiting a while: a way to the sign-in form, as the spinner's Cancel was
            if (stage != WaitStage.HOLD_ON) {
                TextButton(
                    onClick = onOtherAccount,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                ) { Text(stringResource(Res.string.login_startup_other_account)) }
            }
        } else {
            CantReachServer(
                mark = mark,
                topInWindow = with(LocalDensity.current) { topInWindow.toDp() },
                budBelowCentre = if (mark.splash) splashBelowCentre else 0.dp,
                serverUrl = serverUrl,
                waitedSeconds = (breath.breaths * BREATH_MILLIS / 1000).toInt(),
                canReadDownloads = canReadDownloads,
                onTryAgain = onTryAgain,
                onReadDownloads = onReadDownloads,
                onOtherAccount = onOtherAccount,
            )
        }
    }
}

/**
 * The words under the bud: none until its first low point, then they fade in as it breathes in; after that they fade
 * with it, a little less deep.
 */
private fun wordsAlpha(breath: Breath): Float = when {
    breath.breaths == 0 -> 0f
    breath.breaths == 1 && breath.phase < 0.5f -> breath.level
    else -> 0.25f + 0.75f * breath.level
}

/** The waiting bud's size, whether it is the splash's, and how far below the window's centre the words go. */
private class WaitingMark(val size: Dp, val splash: Boolean, val wordsBelow: Dp)

/** The bud stops, faint, where it breathed; under it what to try and the ways on. */
@Composable
private fun BoxWithConstraintsScope.CantReachServer(
    mark: WaitingMark,
    topInWindow: Dp,
    budBelowCentre: Dp,
    serverUrl: String,
    waitedSeconds: Int,
    canReadDownloads: Boolean,
    onTryAgain: () -> Unit,
    onReadDownloads: () -> Unit,
    onOtherAccount: () -> Unit,
) {
    var showDetails by remember { mutableStateOf(false) }
    val host = serverUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
    val still = remember { stillBreath() }
    // the bud keeps its place; the rest scrolls if the screen is too low for all of it
    // where it breathed: centred on the window (this screen may start below the status bar)
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val centre = (if (windowHeight > 0.dp) windowHeight / 2 - topInWindow else maxHeight / 2) + budBelowCentre
    val top = (centre - mark.size / 2).coerceAtLeast(16.dp)
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(top))
        if (mark.splash) {
            SplashBud(breath = still, contentDescription = null, onWindow = false)
        } else {
            BreathingMark(breath = still, size = mark.size, contentDescription = null)
        }
        Column(
            modifier = Modifier.widthIn(max = 420.dp).padding(horizontal = 28.dp).padding(top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.login_startup_unreachable_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    Res.string.startup_step_network,
                    Res.string.startup_step_server,
                    Res.string.startup_step_reopen,
                ).forEach { step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(step),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Button(onClick = onTryAgain, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Text(stringResource(Res.string.login_startup_try_again), Modifier.padding(start = 8.dp))
            }
            if (canReadDownloads) {
                OutlinedButton(onClick = onReadDownloads, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                    Text(stringResource(Res.string.login_startup_read_downloads), Modifier.padding(start = 8.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { showDetails = true }) { Text(stringResource(Res.string.startup_details)) }
                TextButton(onClick = onOtherAccount) {
                    Text(stringResource(Res.string.login_startup_other_account))
                }
            }
        }
    }
    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text(stringResource(Res.string.heartbeat_ok)) }
            },
            text = { Text(stringResource(Res.string.startup_details_text, host, waitedSeconds)) },
        )
    }
}
