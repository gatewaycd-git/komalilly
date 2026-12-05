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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.heartbeat_ok
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_other_account
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_read_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_unreachable_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_almost_there
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_details_text
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_hold_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_network
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_reopen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_step_server
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_taking_longer
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.BREATH_MILLIS
import snd.komelia.ui.common.components.BreathingMark
import snd.komelia.ui.common.components.rememberBreath
import snd.komelia.ui.common.components.stillBreath
import kotlin.time.Duration.Companion.milliseconds

/** Nothing shows before this: a server that answers quickly goes straight from the splash to the app. */
private val SHOW_AFTER = 700.milliseconds

/**
 * The stages of the wait, by breaths: words change only at the low point of one (about 5 s, 15 s, 35 s). Hold on,
 * then almost there, and only then that it's taking longer than usual (the user's order, 5 Dec).
 */
internal enum class WaitStage(val words: StringResource?) {
    HOLD_ON(Res.string.startup_hold_on),
    ALMOST_THERE(Res.string.startup_almost_there),
    TAKING_LONGER(Res.string.startup_taking_longer),
    CANT_REACH(null);

    companion object {
        private const val ALMOST_THERE_AT = 2
        private const val TAKING_LONGER_AT = 6
        private const val CANT_REACH_AT = 13

        fun after(breaths: Int): WaitStage = when {
            breaths >= CANT_REACH_AT -> CANT_REACH
            breaths >= TAKING_LONGER_AT -> TAKING_LONGER
            breaths >= ALMOST_THERE_AT -> ALMOST_THERE
            else -> HOLD_ON
        }
    }
}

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
    var shown by remember(attempt) { mutableStateOf(attempt > 0) }
    LaunchedEffect(attempt) {
        if (shown) return@LaunchedEffect
        delay(SHOW_AFTER)
        shown = true
    }
    if (!shown) {
        Box(Modifier.fillMaxSize())
        return
    }
    val breath = rememberBreath(running = true, restartKey = attempt)
    val stage = WaitStage.after(breath.breaths)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // as large as the splash's, in the same place; smaller where the screen is low (a phone on its side)
        val markSize: Dp = if (maxHeight < 560.dp) 112.dp else 240.dp
        val belowMark = markSize / 2 + 8.dp
        if (stage != WaitStage.CANT_REACH) {
            BreathingMark(
                breath = breath,
                size = markSize,
                contentDescription = stringResource(Res.string.startup_waiting),
                modifier = Modifier.align(Alignment.Center),
            )
            Column(
                modifier = Modifier.align(Alignment.Center).offset(y = belowMark + 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(checkNotNull(stage.words)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    // the words fade with the bud, a little less deep
                    modifier = Modifier.graphicsLayer { alpha = 0.25f + 0.75f * breath.level },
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
                markSize = markSize,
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

/** The bud stops, faint, where it breathed; under it what to try and the ways on. */
@Composable
private fun BoxWithConstraintsScope.CantReachServer(
    markSize: Dp,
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
    val top = (maxHeight / 2 - markSize / 2).coerceAtLeast(16.dp)
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(top))
        BreathingMark(breath = still, size = markSize, contentDescription = null)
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
