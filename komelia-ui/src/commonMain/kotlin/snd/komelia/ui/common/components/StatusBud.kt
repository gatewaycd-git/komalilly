// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.servers_and
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_bud
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_greyed_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_more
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

/** Most marks stacked beside the bud; past that the last place says "+N". */
private const val MOST_MARKS = 3

/** How much lighter a mark is at the top of its breath. */
private const val BREATH_LIGHTER = 0.4f

/** How strongly the pill behind the bud takes its server's colour. */
private const val PILL_ALPHA = 0.18f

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
 * The bud with its marks: beside the title on the top-level screens, just before the ⋮ menu on the pages under them
 * (the user, 5 Dec). Breathes while something is under way ([refreshing], or a server being asked again); stands
 * still once all that is left is decided. Not there at all while there's nothing to say. Tapped, it opens the card;
 * tapped again, closes it.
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
    val wanted = refreshing || marks.isNotEmpty()
    // it folds away only once nothing has been going on for a moment: a server whose state is being worked out
    // again for an instant (another one coming back) doesn't make it fold away and open straight back up
    // on a page just put up it starts folded and opens out once the page has settled, rather than being there
    // already as the page fades in (the user, 5 Dec)
    var shown by remember { mutableStateOf(false) }
    val settled = remember { booleanArrayOf(false) }
    LaunchedEffect(wanted) {
        if (wanted && !settled[0]) delay(OPEN_ON_NEW_PAGE_AFTER_MS)
        if (!wanted) delay(FOLD_AWAY_AFTER_MS)
        settled[0] = true
        shown = wanted
    }
    // a card left open on a screen that goes away doesn't open by itself on the next one
    if (status != null) DisposableEffect(status) { onDispose { status.cardOpen = false } }
    if (!wanted && status != null) LaunchedEffect(status) { status.cardOpen = false }
    // until then, and while it folds away, it keeps what it last said rather than going blank first
    val lastMarks = remember { arrayOf(marks) }
    if (marks.isNotEmpty()) lastMarks[0] = marks
    val drawnMarks = if (wanted) marks else lastMarks[0]
    // it opens out and folds away rather than popping in, so what sits beside it moves smoothly (the user, 5 Dec)
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = expandHorizontally(expandFrom = if (marksFirst) Alignment.End else Alignment.Start) + fadeIn(),
        exit = shrinkHorizontally(shrinkTowards = if (marksFirst) Alignment.End else Alignment.Start) + fadeOut(),
    ) {
        BudContent(status, drawnMarks, refreshing, refreshingDescription, marksFirst)
    }
}

@Composable
private fun BudContent(
    status: BudStatus?,
    marks: List<ServerMark>,
    refreshing: Boolean,
    refreshingDescription: String?,
    marksFirst: Boolean,
) {
    val underWay = refreshing || marks.any { !it.decided }
    val breath = rememberBreath(running = underWay)
    val description = if (marks.isEmpty()) refreshingDescription else stringResource(Res.string.status_bud)
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .then(
                    if (status != null && marks.isNotEmpty()) Modifier.clickable(role = Role.Button) {
                        status.cardOpen = !status.cardOpen
                    } else Modifier
                )
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .padding(horizontal = 2.dp)
                .semantics { description?.let { contentDescription = it } },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            // a soft pill in the first server's colour behind the bud and its marks, so they catch the eye without
            // shouting (the user, 5 Dec); none for a refresh alone, which is no trouble
            val pill = marks.firstOrNull()?.let { Color(it.colour).copy(alpha = PILL_ALPHA) } ?: Color.Transparent
            // the marks pulled in on the bud's stem side leave their room at the pill's end: taken off its padding
            val pulledIn = !marksFirst && marks.isNotEmpty()
            Row(
                modifier = Modifier
                    .background(pill, RoundedCornerShape(50))
                    .padding(start = 6.dp, end = if (pulledIn) 1.dp else 6.dp, top = 4.dp, bottom = 4.dp)
                    .animateContentSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val stack: @Composable () -> Unit = {
                    if (marks.isNotEmpty()) MarkStack(marks, breath.takeIf { underWay })
                }
                // beside the title the marks follow the bud; beside the menu they come before it (the user, 5 Dec)
                // the bud's drawing leaves room either side of it already: the marks sit right against it
                if (marksFirst) stack()
                BreathingMark(breath = breath, size = 22.dp, contentDescription = null)
                // the bud's drawing has more room on its stem's side: pulled in to sit as close as on the leaf's side
                if (pulledIn) Box(Modifier.offset(x = (-5).dp)) { stack() }
            }
        }
        if (status != null) StatusCard(status, marks, expanded = status.cardOpen && marks.isNotEmpty())
    }
}

/** Up to three marks one above the other; a fourth and more: the third place says "+N". */
@Composable
private fun MarkStack(marks: List<ServerMark>, breath: Breath?) {
    val drawn = if (marks.size > MOST_MARKS) marks.take(MOST_MARKS - 1) else marks
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
