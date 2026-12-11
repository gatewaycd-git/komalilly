// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_go_online
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_and
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_fine
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_bud
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_greyed_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_local_only
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_more
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_offline_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_retrying
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_sign_in_action
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_toast_several
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_try_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_unreachable_downloads
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.looks.OnLookColour
import snd.komelia.ui.heartbeat.ServerIssue
import snd.komelia.ui.heartbeat.ServerMark
import snd.komelia.ui.heartbeat.newlyUnreachable
import snd.komelia.ui.platform.cursorForHand

/** Most marks stacked beside the bud; past that the last place says "+N". */
private const val MOST_MARKS = 3

/** How much lighter a mark is at the top of its breath. */
private const val BREATH_LIGHTER = 0.4f

/** How long a newly put-up page settles before its bud opens out. */
private const val OPEN_ON_NEW_PAGE_AFTER_MS = 350L

/** How long nothing must be going on before the bud folds away. */
private const val FOLD_AWAY_AFTER_MS = 1500L

/** A mark beside the bud, its edge included: the mockup's size (about 9 dp drawn), the user's design. */
private val MARK_SIZE = 10.dp

/** How long the message for a newly decided server stays (the user: it goes by itself, like any toast). */
private const val MESSAGE_MILLIS = 5_000L

/**
 * fork: the servers' state for the bud on every screen's top bar (the user's design, 5 Dec 2026): the marks beside
 * it, the card it opens and the message that rises once something is decided. One for the app, so the card the
 * message's Details opens is the one under the bud on screen.
 */
@Stable
class BudStatus(
    val marks: StateFlow<List<ServerMark>>,
    val showingDownloads: StateFlow<Boolean>,
    val canGoOffline: StateFlow<Boolean>,
    val tryNow: () -> Unit,
    val signIn: (url: String) -> Unit,
    val goOffline: () -> Unit,
    /** fork: the server the app went offline from by itself as it started, until the message has said so. */
    val startupOffline: StateFlow<ServerMark?> = MutableStateFlow(null),
    val startupOfflineSaid: () -> Unit = {},
    /** Offline mode (no marks then): the card says so instead of "fine". */
    val offline: StateFlow<Boolean> = MutableStateFlow(false),
    /** Offline with a Komga server to go back to; false: local libraries only, nothing to reach. */
    val canGoOnline: StateFlow<Boolean> = MutableStateFlow(false),
    val goOnline: () -> Unit = {},
) {
    /** The card under the bud is open. */
    var cardOpen by mutableStateOf(false)

    /** The servers the message names (newly decided unreachable); none: no message. */
    var message by mutableStateOf<List<ServerMark>>(emptyList())

    /** The marks the message last went by: kept here, so a screen with its own message doesn't name them again. */
    internal var lastSeen: List<ServerMark> = emptyList()

    /** The message names the server the app went offline from at start-up ("showing your downloads"). */
    internal var startupMessage by mutableStateOf(false)
}

/** The app's [BudStatus]; none (sign-in, previews): the bud only breathes for the screen's own work. */
val LocalBudStatus = staticCompositionLocalOf<BudStatus?> { null }

/**
 * fork: the phone's [BudStatus] for the screens opened over the main screen (Settings): the main screen leaves it here,
 * and the app's root shows the message while such a screen has a bud.
 */
@Stable
class RootBudStatus {
    var status by mutableStateOf<BudStatus?>(null)

    /** Buds on screen that took [status] from here. */
    internal var budsOnScreen by mutableIntStateOf(0)
}

val LocalRootBudStatus = staticCompositionLocalOf<RootBudStatus?> { null }

/** The [BudStatus] for a bud here: the main screen's, else the one left at the root. */
@Composable
fun currentBudStatus(): BudStatus? = LocalBudStatus.current ?: LocalRootBudStatus.current?.status

/**
 * The bud in a round button, always there with the app's server status (the user, 10 Dec): beside the title on the
 * top-level screens, just before the ⋮ menu on the pages under them (the user, 5 Dec). Breathes while something is
 * under way ([refreshing], or a server being asked again); stands still otherwise. With marks the button widens into
 * a pill that holds them. Tapped, it opens the card (all fine: it says so); tapped again, closes it. Without a
 * [status] (sign-in, previews) it is only there while the screen's own work is under way.
 */
@Composable
fun StatusBud(
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    refreshingDescription: String? = null,
    marksFirst: Boolean = false,
    status: BudStatus? = currentBudStatus(),
) {
    val root = LocalRootBudStatus.current
    // taken from the root: the root shows the message while it is on screen
    val fromRoot = status != null && LocalBudStatus.current == null && status === root?.status
    if (fromRoot) root?.let { counted ->
        DisposableEffect(counted) {
            counted.budsOnScreen += 1
            onDispose { counted.budsOnScreen -= 1 }
        }
    }
    val marks = status?.marks?.collectAsState()?.value ?: emptyList()
    // a card left open on a screen that goes away doesn't open by itself on the next one
    if (status != null) DisposableEffect(status) { onDispose { status.cardOpen = false } }
    val marksShown = rememberSettled(marks.isNotEmpty())
    // until then, and while they fold away, the marks keep what they last said rather than going blank first
    val lastMarks = remember { arrayOf(marks) }
    if (marks.isNotEmpty()) lastMarks[0] = marks
    if (status != null) {
        BudButton(status, lastMarks[0], marksShown, refreshing, refreshingDescription, marksFirst, modifier)
        return
    }
    // no app status: the bud only says the screen's own work is under way, opening out and folding away
    AnimatedVisibility(
        visible = rememberSettled(refreshing),
        modifier = modifier,
        enter = expandHorizontally(expandFrom = if (marksFirst) Alignment.End else Alignment.Start) + fadeIn(),
        exit = shrinkHorizontally(shrinkTowards = if (marksFirst) Alignment.End else Alignment.Start) + fadeOut(),
    ) {
        BudButton(null, emptyList(), false, refreshing, refreshingDescription, marksFirst)
    }
}

/**
 * [wanted], settled: it goes false only once nothing has been going on for a moment, so a server whose state is being
 * worked out again for an instant (another one coming back) doesn't make the marks fold away and open straight back
 * up; on a page just put up it turns true once the page has settled, rather than already as the page fades in (the
 * user, 5 Dec).
 */
@Composable
private fun rememberSettled(wanted: Boolean): Boolean {
    var shown by remember { mutableStateOf(false) }
    val settled = remember { booleanArrayOf(false) }
    LaunchedEffect(wanted) {
        if (wanted && !settled[0]) delay(OPEN_ON_NEW_PAGE_AFTER_MS)
        if (!wanted) delay(FOLD_AWAY_AFTER_MS)
        settled[0] = true
        shown = wanted
    }
    return shown
}

@Composable
private fun BudButton(
    status: BudStatus?,
    marks: List<ServerMark>,
    marksShown: Boolean,
    refreshing: Boolean,
    refreshingDescription: String?,
    marksFirst: Boolean,
    modifier: Modifier = Modifier,
) {
    val underWay = refreshing || (marksShown && marks.any { !it.decided })
    val breath = rememberBreath(running = underWay)
    val description = if (status == null) refreshingDescription else stringResource(Res.string.status_bud)
    Box(modifier) {
        // the touch area is the usual 48 dp; the button drawn in it is the app's usual round one (RoundIconButton):
        // widened into a pill while it holds marks (the user, 10 Dec)
        // a little room either side, so it doesn't touch the title or the menu even when widened into a pill
        Box(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .then(
                        if (status != null) Modifier.cursorForHand().clickable(role = Role.Button) {
                            status.cardOpen = !status.cardOpen
                        } else Modifier
                    )
                    .heightIn(min = 40.dp)
                    .widthIn(min = 40.dp)
                    .padding(horizontal = 9.dp)
                    .semantics { description?.let { contentDescription = it } },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                // the marks pulled in on the bud's stem side: the bud's drawing has more room on that side
                val stack: @Composable () -> Unit = {
                    AnimatedVisibility(
                        visible = marksShown && marks.isNotEmpty(),
                        enter = expandHorizontally(expandFrom = Alignment.CenterHorizontally) + fadeIn(),
                        exit = shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally) + fadeOut(),
                    ) {
                        Box(if (marksFirst) Modifier else Modifier.offset(x = (-5).dp)) {
                            MarkStack(marks, breath.takeIf { underWay })
                        }
                    }
                }
                // beside the title the marks follow the bud; beside the menu they come before it (the user, 5 Dec)
                if (marksFirst) stack()
                BreathingMark(breath = breath, size = 22.dp, contentDescription = null)
                if (!marksFirst) stack()
            }
        }
        if (status != null) StatusCard(status, if (marksShown) marks else emptyList(), expanded = status.cardOpen)
    }
}

/** The test tag on the marks beside the bud while they are shown. */
internal const val BUD_MARKS_TAG = "bud-marks"

/** Up to three marks one above the other; a fourth and more: the third place says "+N". */
@Composable
private fun MarkStack(marks: List<ServerMark>, breath: Breath?) {
    val drawn = if (marks.size > MOST_MARKS) marks.take(MOST_MARKS - 1) else marks
    Column(verticalArrangement = Arrangement.spacedBy(1.dp), modifier = Modifier.testTag(BUD_MARKS_TAG)) {
        // only a mark still being worked out breathes; a decided one stays as it is
        drawn.forEach { mark -> MarkIcon(mark, MARK_SIZE, breath.takeIf { !mark.decided }) }
        if (marks.size > MOST_MARKS) Box(Modifier.size(MARK_SIZE), contentAlignment = Alignment.Center) {
            Text(
                stringResource(Res.string.status_more, marks.size - drawn.size),
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The server's colour in the shape of its issue, on a thin dark edge (see [markVector]). With a [breath] it breathes
 * brighter than it rests, never dimmer (the user, 5 Dec): a lighter copy of its colour swells over it and fades back.
 */
@Composable
fun MarkIcon(mark: ServerMark, size: Dp, breath: Breath? = null) {
    val edge = OnLookColour.copy(alpha = 0.8f)
    val vector = remember(mark.issue, mark.colour, size) {
        markVector(mark.issue, Color(mark.colour), edge, size, edgeWidth = 0.5.dp)
    }
    Box(Modifier.size(size)) {
        Image(rememberVectorPainter(vector), contentDescription = null, modifier = Modifier.size(size))
        if (breath != null) {
            val bright = remember(mark.issue, mark.colour, size) {
                val lighter = lerp(Color(mark.colour), Color.White, BREATH_LIGHTER)
                markVector(mark.issue, lighter, Color.Transparent, size, edgeWidth = 0.dp)
            }
            Image(
                rememberVectorPainter(bright),
                contentDescription = null,
                // read while drawing only, as the bud's own breath
                modifier = Modifier.size(size).graphicsLayer { alpha = breath.level },
            )
        }
    }
}

/** What the marks mean, a row each, with what can be done about it. */
@Composable
private fun StatusCard(status: BudStatus, marks: List<ServerMark>, expanded: Boolean) {
    val showingDownloads = status.showingDownloads.collectAsState().value
    val canGoOffline = status.canGoOffline.collectAsState().value
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { status.cardOpen = false },
        modifier = Modifier.widthIn(max = 320.dp),
    ) {
        if (marks.isEmpty()) NothingWrongRow(status)
        marks.forEach { mark ->
            val downloadsStandIn = mark.shown && showingDownloads
            Row(
                Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MarkIcon(mark, 20.dp)
                Column(Modifier.weight(1f)) {
                    Text(rowText(mark, downloadsStandIn), style = MaterialTheme.typography.bodyMedium)
                    if (mark.issue == ServerIssue.UNREACHABLE && !downloadsStandIn) Text(
                        stringResource(Res.string.status_greyed_out),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val action: Pair<String, () -> Unit> = when {
                    mark.issue == ServerIssue.SIGN_IN ->
                        stringResource(Res.string.status_sign_in_action) to { status.signIn(mark.url) }

                    mark.issue == ServerIssue.RETRYING -> stringResource(Res.string.status_try_now) to status.tryNow
                    mark.shown && canGoOffline && !showingDownloads ->
                        stringResource(Res.string.status_go_offline) to status.goOffline

                    else -> stringResource(Res.string.status_try_again) to status.tryNow
                }
                TextButton(onClick = {
                    status.cardOpen = false
                    action.second()
                }) { Text(action.first) }
            }
        }
    }
}

/**
 * The card with no marks (the user, 10 Dec): networking is fine; or offline mode, with Go online when there's a
 * server to go back to; or only local libraries, which need no network.
 */
@Composable
private fun NothingWrongRow(status: BudStatus) {
    val offline = status.offline.collectAsState().value
    val canGoOnline = status.canGoOnline.collectAsState().value
    Row(
        Modifier.padding(start = 16.dp, end = if (offline && canGoOnline) 8.dp else 16.dp, top = 6.dp, bottom = 6.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            when {
                !offline -> Icons.Rounded.CheckCircle
                canGoOnline -> Icons.Rounded.CloudOff
                else -> Icons.Rounded.PhoneAndroid
            },
            contentDescription = null,
            tint = if (offline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            stringResource(
                when {
                    !offline -> Res.string.status_all_fine
                    canGoOnline -> Res.string.status_offline_mode
                    else -> Res.string.status_local_only
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (offline && canGoOnline) TextButton(onClick = {
            status.cardOpen = false
            status.goOnline()
        }) { Text(stringResource(Res.string.offline_go_online)) }
    }
}

@Composable
private fun rowText(mark: ServerMark, downloadsStandIn: Boolean): String = when (mark.issue) {
    ServerIssue.RETRYING -> stringResource(Res.string.status_retrying, mark.name)
    ServerIssue.SIGN_IN -> stringResource(Res.string.status_sign_in, mark.name)
    ServerIssue.UNREACHABLE ->
        if (downloadsStandIn) stringResource(Res.string.status_unreachable_downloads, mark.name)
        else stringResource(Res.string.status_unreachable, mark.name)
}

/**
 * The message that rises once a server is decided unreachable: its coloured mark, what happened and Details (the
 * bud's card). Several at once: one message naming them together. Goes by itself after a few seconds; the still bud
 * and its mark keep saying it.
 */
@Composable
fun StatusMessage(status: BudStatus, modifier: Modifier = Modifier) {
    val marks = status.marks.collectAsState().value
    LaunchedEffect(marks) {
        val new = newlyUnreachable(status.lastSeen, marks)
        status.lastSeen = marks
        if (new.isNotEmpty()) status.message = new
        // one no longer unreachable isn't named any more (offline at start-up has no marks: its message stays)
        if (!status.startupMessage) {
            status.message = status.message.filter { named ->
                marks.any { it.url == named.url && it.issue == named.issue }
            }
        }
    }
    // fork: offline by itself at start-up: said once, in the same words, instead of the old notice with an X
    val startup = status.startupOffline.collectAsState().value
    LaunchedEffect(startup) {
        if (startup == null) return@LaunchedEffect
        status.startupOfflineSaid()
        status.startupMessage = true
        status.message = listOf(startup)
    }
    val message = status.message
    LaunchedEffect(message) {
        if (message.isEmpty()) return@LaunchedEffect
        delay(MESSAGE_MILLIS)
        status.message = emptyList()
        status.startupMessage = false
    }
    // the last one named, kept while it fades out
    var last by remember { mutableStateOf(message) }
    if (message.isNotEmpty()) last = message
    val showingDownloads = status.showingDownloads.collectAsState().value
    AnimatedVisibility(
        visible = message.isNotEmpty(),
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 6.dp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 560.dp),
        ) {
            Row(
                Modifier.padding(start = 18.dp, end = 6.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    last.take(MOST_MARKS).forEach { MarkIcon(it, 18.dp) }
                }
                Text(
                    messageText(last, showingDownloads || status.startupMessage),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // offline at start-up: the bud's card has nothing to show (the Offline bar has Go online)
                if (!status.startupMessage) TextButton(
                    onClick = {
                        status.message = emptyList()
                        status.cardOpen = true
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
                ) { Text(stringResource(Res.string.status_details)) }
                else Spacer(Modifier.width(12.dp))
            }
        }
    }
}

@Composable
private fun messageText(named: List<ServerMark>, showingDownloads: Boolean): String = when {
    named.isEmpty() -> ""
    named.size == 1 && named.single().shown && showingDownloads ->
        stringResource(Res.string.status_unreachable_downloads, named.single().name)

    named.size == 1 -> stringResource(Res.string.status_unreachable, named.single().name)
    named.size == 2 -> stringResource(
        Res.string.status_unreachable,
        stringResource(Res.string.servers_and, named[0].name, named[1].name),
    )

    else -> stringResource(Res.string.status_toast_several, named.size)
}

/** The message for the screens opened over the main screen, while one of them shows a bud (see [RootBudStatus]). */
@Composable
fun RootStatusMessage(root: RootBudStatus, modifier: Modifier = Modifier) {
    val status = root.status ?: return
    if (root.budsOnScreen > 0) StatusMessage(status, modifier)
}
