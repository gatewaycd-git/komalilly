// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark_bold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_certificate
import snd.komelia.ui.error.certificateWords
import snd.komelia.http.CertificateChecks
import androidx.compose.animation.AnimatedVisibility
import snd.komelia.ui.platform.reducedMotion
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_1
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_2
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_3
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_4
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_5
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_6
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_7
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_all_well_tickles
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_bud
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_details
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_greyed_out
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_local_only
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_offline_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_retrying
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_sign_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_sign_in_action
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_toast_several
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_check_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_slow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_downloads_looking
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_downloads_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_downloads_missing_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_looking
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_missing_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_choose_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_no_leave_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_downloads_no_leave
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_folder_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_toast_folders
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_toast_problems
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_slow_note
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_try_now
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_unreachable
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_unreachable_downloads
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_books_looking
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_books_missing
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.status_books_show
import snd.komelia.ui.common.looks.OnLookColour
import snd.komelia.ui.heartbeat.FolderKind
import snd.komelia.ui.heartbeat.MissingDownloadsDialog
import snd.komelia.ui.heartbeat.MissingDownloadsState
import snd.komelia.ui.heartbeat.ServerIssue
import snd.komelia.ui.heartbeat.ServerMark
import snd.komelia.ui.heartbeat.newlyUnreachable
import snd.komelia.ui.platform.cursorForHand
import kotlin.random.Random
import org.jetbrains.compose.resources.StringResource

/** Most marks stacked beside the bud; past that the last place says "+N". */
private const val MOST_MARKS = 3

/** How much lighter a mark is at the top of its breath. */
private const val BREATH_LIGHTER = 0.4f

/** How long a newly put-up page settles before its bud opens out. */
private const val OPEN_ON_NEW_PAGE_AFTER_MS = 350L

/** How long nothing must be going on before the bud folds away. */
private const val FOLD_AWAY_AFTER_MS = 1500L

/** The bud's button: as big as the app's other round buttons (RoundIconButton). */
private val BUTTON_SIZE = 40.dp

/** The same gap between a screen's title and the bud on every screen. */
private val TITLE_GAP = 12.dp

/** The bud in its button: a little bigger than the 22 dp it was, as heavy as the row's other icons. */
private val BUD_SIZE = 24.dp

/** The bud's drawing moved to look centred in its circle (measured on screen: its leaf weighs it left and low). */
private val BUD_NUDGE_X = 2.5.dp
private val BUD_NUDGE_Y = (-1.5).dp

/** The button's outline with nothing wrong: as heavy as the library pill's. */
private val OUTLINE_WIDTH = 1.5.dp

/** The ring in the servers' colours while something is wrong, and the gap between its parts. */
private val RING_WIDTH = 2.5.dp
private const val RING_GAP_DEGREES = 16f
private const val RING_FADE_MILLIS = 400

/** How strongly the button's face takes the first server's colour while something is wrong. */
private const val WASH = 0.14f

/** The ping going out from the button when a server gets a new issue: how long, how far, how strong. */
private const val PING_MILLIS = 900
private val PING_REACH = 6.dp
private const val PING_ALPHA = 0.7f

/**
 * The ripple going out from a ring that breathes, one with each breath as it lets go: how far and how strong (the
 * user, 11 Dec: very subtle; a server's colour can be close to the app's own green, so colour alone is easy to miss).
 */
private val RIPPLE_REACH = 7.dp
private const val RIPPLE_ALPHA = 0.45f

/** How long the bud shows that a server is being asked after Try again, before it says it still can't reach it. */
internal const val ASKING_AGAIN_MILLIS = 4_000L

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
    /** fork (11 Dec): opens the settings where a missing folder can be chosen again. */
    val folderSettings: (FolderKind) -> Unit = {},
    /** fork (12 Dec): the list of downloaded books that can't be found. */
    val missingDownloads: MissingDownloadsState? = null,
    /** fork (19 Dec): takes a folder chosen again whose leave to read was gone ([ServerMark.noLeave]). */
    val chooseAgain: ChooseFolderAgain? = null,
) {
    /** fork (19 Dec): the folder being chosen again, from the card; null: none. */
    var choosingAgain by mutableStateOf<ServerMark?>(null)

    /** The card under the bud is open. */
    var cardOpen by mutableStateOf(false)

    /** The servers the message names (newly decided unreachable); none: no message. */
    var message by mutableStateOf<List<ServerMark>>(emptyList())

    /** The marks the message last went by: kept here, so a screen with its own message doesn't name them again. */
    internal var lastSeen: List<ServerMark> = emptyList()

    /** The server asked again from the card, until its answer has had time to come: the bud breathes meanwhile. */
    internal var askingAgain by mutableStateOf<String?>(null)

    internal fun askAgain(mark: ServerMark) {
        askingAgain = mark.url
        tryNow()
    }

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

/**
 * fork (29 Dec): what the pages under a window's top bar are doing. The top bar's bud breathes for it, and the pages
 * show none of their own: on a computer a second bud came up beside Customize whenever Home refreshed.
 */
@Stable
class PagesWork {
    private var underWay by mutableIntStateOf(0)
    val isUnderWay: Boolean get() = underWay > 0

    @Composable
    internal fun Working() = DisposableEffect(this) {
        underWay += 1
        onDispose { underWay -= 1 }
    }
}

/** Set where a top bar has the bud (the desktop's main window); null: each page has its own. */
val LocalPagesWork = staticCompositionLocalOf<PagesWork?> { null }

/** The [BudStatus] for a bud here: the main screen's, else the one left at the root. */
@Composable
fun currentBudStatus(): BudStatus? = LocalBudStatus.current ?: LocalRootBudStatus.current?.status

/**
 * The bud in a round button, always there with the app's status (the user, 10 Dec): at the right end of a screen's
 * title row, in the same place on every screen ([atEnd], see [BudTitleRow]); the desktop top bar has it at its own
 * right end ([besideMenu]). Breathes while something is under way ([refreshing]) or a server has a problem; stands
 * still otherwise. Once the problem is certain its ring says so too (see [drawBudRing]). Tapped, it opens the card
 * (nothing wrong: it says so); tapped again, closes it. Without a [status] (sign-in, previews) it is only there
 * while the screen's own work is under way.
 */
@Composable
fun StatusBud(
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    refreshingDescription: String? = null,
    besideMenu: Boolean = false,
    atEnd: Boolean = false,
    status: BudStatus? = currentBudStatus(),
) {
    val underTopBar = LocalPagesWork.current
    if (underTopBar != null) {
        if (refreshing) underTopBar.Working()
        return
    }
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
        val padding = budPadding(besideMenu, atEnd)
        BudButton(status, lastMarks[0], marksShown, refreshing, refreshingDescription, padding, modifier)
        return
    }
    // no app status: the bud only says the screen's own work is under way, opening out and folding away
    AnimatedVisibility(
        visible = rememberSettled(refreshing),
        modifier = modifier,
        enter = expandHorizontally(expandFrom = growFrom(besideMenu, atEnd)) + fadeIn(),
        exit = shrinkHorizontally(shrinkTowards = growFrom(besideMenu, atEnd)) + fadeOut(),
    ) {
        BudButton(null, emptyList(), false, refreshing, refreshingDescription, budPadding(besideMenu, atEnd))
    }
}

/** Where the bud opens out from: the title's side, or the row's end. */
private fun growFrom(besideMenu: Boolean, atEnd: Boolean) = when {
    besideMenu || atEnd -> Alignment.End
    else -> Alignment.Start
}

/**
 * Room around the button: at a title row's end none (the row keeps its gaps); beside the menu a little either side;
 * beside a title the same gap from the title on every screen.
 */
private fun budPadding(besideMenu: Boolean, atEnd: Boolean) = when {
    atEnd -> PaddingValues(0.dp)
    besideMenu -> PaddingValues(horizontal = 4.dp)
    else -> PaddingValues(start = TITLE_GAP, end = 4.dp)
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
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val marked = if (marksShown) marks else emptyList()
    // the user, 11 Dec: something noticed, the bud breathes; once it is certain the ring takes the server's colour and
    // ripples as well, whatever it is. The ring and its ping wait out a short miss (see [lastedTrouble])
    val asking = status?.askingAgain
    val underWay = refreshing || asking != null || marked.isNotEmpty()
    if (status != null) SayWhenStillUnreachable(status)
    val trouble = lastedTrouble(marked)
    val breath = rememberBreath(running = underWay)
    val description = if (status == null) refreshingDescription else stringResource(Res.string.status_bud)
    // the ring takes the servers' colours and gives them back slowly, rather than switching at once
    val troubleShown by animateFloatAsState(if (trouble.isNotEmpty()) 1f else 0f, tween(RING_FADE_MILLIS))
    val lastTrouble = remember { arrayOf(trouble) }
    if (trouble.isNotEmpty()) lastTrouble[0] = trouble
    val ring = lastTrouble[0].take(MOST_MARKS)
    val ping = rememberPing(trouble)
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    // the outline as heavy as the row's other buttons' (the library pill), so it reads as one to press (the user)
    val outline = MaterialTheme.colorScheme.secondary
    Box(modifier.padding(padding)) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(BUTTON_SIZE)
                    .drawBehind {
                        drawBudRing(base, outline, ring, troubleShown, breath, ping.value)
                    }
                    .clip(CircleShape)
                    .then(
                        if (status != null) Modifier.cursorForHand().clickable(role = Role.Button) {
                            status.cardOpen = !status.cardOpen
                        } else Modifier
                    )
                    .then(if (trouble.isNotEmpty()) Modifier.testTag(BUD_TROUBLE_TAG) else Modifier)
                    .semantics { description?.let { contentDescription = it } },
                contentAlignment = Alignment.Center,
            ) {
                // the bud's drawing has its leaf to one side and its weight low: nudged to look centred in the circle;
                // drawn heavier than elsewhere, so its breathing is plain to see (the user, 10 Dec)
                BreathingMark(
                    breath = breath,
                    size = BUD_SIZE,
                    contentDescription = null,
                    modifier = Modifier.offset(x = BUD_NUDGE_X, y = BUD_NUDGE_Y),
                    drawing = Res.drawable.komalilly_mark_bold,
                )
            }
        }
        // the card says what is so already during the short miss the ring waits out: it said "All's well" meanwhile
        if (status != null) StatusCard(status, marked, expanded = status.cardOpen)
    }
}

/**
 * fork (10 Dec): [marks] without the servers being asked again for less than [RETRY_GRACE_MILLIS]: a phone just
 * unlocked often takes a few seconds to get its network back, and that shouldn't look like something is really wrong
 * (the user). Until then only the bud breathes; the ring takes the server's colour once the wait has lasted. Anything
 * decided (down, sign in) or slow shows at once: those have waited already.
 */
@Composable
private fun lastedTrouble(marks: List<ServerMark>): List<ServerMark> {
    val retrying = marks.filter { it.issue == ServerIssue.RETRYING }.map { it.url }
    val lasted = remember { mutableStateListOf<String>() }
    LaunchedEffect(retrying) { lasted.retainAll(retrying.toSet()) }
    retrying.forEach { url ->
        key(url) {
            LaunchedEffect(url) {
                delay(RETRY_GRACE_MILLIS)
                if (url !in lasted) lasted += url
            }
        }
    }
    return marks.filter { it.issue != ServerIssue.RETRYING || it.url in lasted }
}

/** How long a server is asked again before the bud's ring takes its colour ([lastedTrouble]). */
internal const val RETRY_GRACE_MILLIS = 15_000L

/** The test tag on the bud's button while its ring says something is wrong. */
internal const val BUD_TROUBLE_TAG = "bud-trouble"

/**
 * A ping, 0 to 1, run once each time a server gets a new issue: a soft ring going out from the button and fading, so
 * the change catches the eye (the user, 10 Dec: subtle yet obvious). Not with the device asking for no animations.
 */
@Composable
private fun rememberPing(trouble: List<ServerMark>): Animatable<Float, AnimationVector1D> {
    val ping = remember { Animatable(0f) }
    val still = reducedMotion()
    // a slow server gets no ping: only its colour and breathing (the user, 10 Dec)
    val issues = trouble.filter { it.issue != ServerIssue.SLOW }.map { it.url to it.issue }.toSet()
    val seen = remember { arrayOf(emptySet<Pair<String, ServerIssue>>()) }
    LaunchedEffect(issues) {
        val added = issues - seen[0]
        seen[0] = issues
        if (added.isEmpty() || still) return@LaunchedEffect
        try {
            ping.snapTo(0f)
            ping.animateTo(1f, tween(PING_MILLIS, easing = LinearOutSlowInEasing))
        } finally {
            ping.snapTo(0f)
        }
    }
    return ping
}

/**
 * The button's face and ring. Nothing wrong: a round button outlined like the library pill. Something wrong: a thicker
 * ring in the server's colour, one part for each server (up to three), and a faint wash of the first one's colour
 * inside; each part grows brighter with the [breath] and sends out ripples. [shown] fades between the two; [ping]
 * draws the ping.
 */
private fun DrawScope.drawBudRing(
    base: Color,
    outline: Color,
    ring: List<ServerMark>,
    shown: Float,
    breath: Breath,
    ping: Float,
) {
    val radius = size.minDimension / 2
    val first = ring.firstOrNull()?.let { Color(it.colour) }
    drawCircle(if (first != null) lerp(base, first, WASH * shown) else base)
    if (shown < 1f) {
        val line = OUTLINE_WIDTH.toPx()
        drawCircle(outline.copy(alpha = outline.alpha * (1f - shown)), radius - line / 2, style = Stroke(line))
    }
    if (shown > 0f && ring.isNotEmpty()) {
        val width = RING_WIDTH.toPx()
        val inset = Offset(width / 2, width / 2)
        val arcSize = Size(size.width - width, size.height - width)
        val part = 360f / ring.size
        val gap = if (ring.size > 1) RING_GAP_DEGREES else 0f
        ring.forEachIndexed { i, mark ->
            val colour = Color(mark.colour)
            val start = -90f + i * part + gap / 2
            val stroke = Stroke(width, cap = if (gap > 0f) StrokeCap.Round else StrokeCap.Butt)
            drawArc(colour.copy(alpha = shown), start, part - gap, false, inset, arcSize, style = stroke)
            val lighter = lerp(colour, Color.White, BREATH_LIGHTER)
            val level = shown * breath.level
            drawArc(lighter.copy(alpha = level), start, part - gap, false, inset, arcSize, style = stroke)
            drawRipple(colour, start, part - gap, shown, breath.phase)
        }
    }
    if (first != null && ping > 0f && ping < 1f) {
        drawCircle(
            first.copy(alpha = (1f - ping) * PING_ALPHA),
            radius = radius + PING_REACH.toPx() * ping,
            style = Stroke(RING_WIDTH.toPx() * (1f - ping) + 0.5.dp.toPx()),
        )
    }
}

/** One ripple of a breathing ring: out from it and gone while the breath lets go ([phase] 0.5 to 1). */
private fun DrawScope.drawRipple(colour: Color, start: Float, sweep: Float, shown: Float, phase: Float) {
    val gone = (phase - 0.5f) * 2
    if (gone <= 0f) return
    val reach = RIPPLE_REACH.toPx() * gone
    drawArc(
        color = colour.copy(alpha = shown * RIPPLE_ALPHA * (1f - gone)),
        startAngle = start,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(-reach, -reach),
        size = Size(size.width + reach * 2, size.height + reach * 2),
        style = Stroke(1.5.dp.toPx(), cap = if (sweep < 360f) StrokeCap.Round else StrokeCap.Butt),
    )
}

/**
 * fork (11 Dec): after Try again the server still doesn't answer: the message says so once more. The card just closed
 * and nothing showed that it had been tried.
 */
@Composable
private fun SayWhenStillUnreachable(status: BudStatus) {
    val asked = status.askingAgain
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        delay(ASKING_AGAIN_MILLIS)
        status.askingAgain = null
        status.message = status.marks.value.filter { it.url == asked && it.isOutOfReach }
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
        // offline mode and its Go online stay in the card beside a missing folder
        val offlineToo = status.offline.collectAsState().value && status.canGoOnline.collectAsState().value
        if (marks.isEmpty() || offlineToo) NothingWrongRow(status)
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
                    if (mark.issue == ServerIssue.SLOW) Text(
                        stringResource(Res.string.status_slow_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // missing books: their list says it
                    if (mark.issue == ServerIssue.FOLDER_MISSING && mark.folder != FolderKind.DOWNLOADED_BOOKS) Text(
                        stringResource(
                            when {
                                mark.noLeave -> Res.string.status_folder_no_leave_note
                                mark.folder == FolderKind.DOWNLOADS -> Res.string.status_downloads_missing_note
                                else -> Res.string.status_folder_missing_note
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (mark.issue == ServerIssue.UNREACHABLE && !downloadsStandIn) Text(
                        stringResource(Res.string.status_greyed_out),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val action: Pair<String, () -> Unit> = when {
                    mark.issue == ServerIssue.SIGN_IN ->
                        stringResource(Res.string.status_sign_in_action) to { status.signIn(mark.url) }

                    mark.issue == ServerIssue.RETRYING ->
                        stringResource(Res.string.status_try_now) to { status.askAgain(mark) }

                    mark.issue == ServerIssue.SLOW ->
                        stringResource(Res.string.status_check_again) to { status.askAgain(mark) }

                    // fork (19 Dec): looking again or Settings can't give leave back; choosing the folder can
                    mark.issue == ServerIssue.FOLDER_MISSING && mark.noLeave && status.chooseAgain != null ->
                        stringResource(Res.string.status_folder_choose_again) to { status.choosingAgain = mark }

                    mark.issue == ServerIssue.FOLDER_MISSING && mark.folder == FolderKind.DOWNLOADED_BOOKS ->
                        stringResource(Res.string.status_books_show) to { status.missingDownloads?.open() ?: Unit }

                    mark.issue == ServerIssue.FOLDER_MISSING ->
                        stringResource(Res.string.status_folder_settings) to
                            { status.folderSettings(mark.folder ?: FolderKind.LOCAL_LIBRARY) }

                    mark.shown && canGoOffline && !showingDownloads ->
                        stringResource(Res.string.status_go_offline) to status.goOffline

                    else -> stringResource(Res.string.status_try_again) to { status.askAgain(mark) }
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
 * The card with no marks (the user, 10 Dec): all is well, said a different way each time it opens, and not only
 * about the network, so the card can later say more than the servers' state; or offline mode, with Go online when
 * there's a server to go back to; or only local libraries, which need no network.
 */
@Composable
private fun NothingWrongRow(status: BudStatus) {
    val offline = status.offline.collectAsState().value
    val canGoOnline = status.canGoOnline.collectAsState().value
    // picked as the card opens (the row is only there while it is open), so it stays put while it is read
    val allWell = remember { allWellLine() }
    Row(
        Modifier.padding(start = 16.dp, end = if (offline && canGoOnline) 8.dp else 16.dp, top = 6.dp, bottom = 6.dp)
            .heightIn(min = 40.dp)
            .then(if (offline) Modifier else Modifier.testTag(BUD_ALL_WELL_TAG)),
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
                    !offline -> allWell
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

/** The card's row when all is well, while it is open. */
internal const val BUD_ALL_WELL_TAG = "bud-all-well"

/** The ways the card says all is well, one picked each time it opens. */
private val ALL_WELL = listOf(
    Res.string.status_all_well_1,
    Res.string.status_all_well_2,
    Res.string.status_all_well_3,
    Res.string.status_all_well_4,
    Res.string.status_all_well_5,
    Res.string.status_all_well_6,
    Res.string.status_all_well_7,
)

/** One time in this many, opening the card when all is well tickles the bud (the user, 11 Dec). */
internal const val TICKLE_ONE_IN = 50

/** What the card says when all is well: one of [ALL_WELL], or now and then that it tickles. */
internal fun allWellLine(random: Random = Random): StringResource =
    if (random.nextInt(TICKLE_ONE_IN) == 0) Res.string.status_all_well_tickles else ALL_WELL.random(random)


@Composable
private fun rowText(mark: ServerMark, downloadsStandIn: Boolean): String = when (mark.issue) {
    ServerIssue.RETRYING -> when (mark.folder) {
        FolderKind.LOCAL_LIBRARY -> stringResource(Res.string.status_folder_looking, mark.name)
        FolderKind.DOWNLOADS -> stringResource(Res.string.status_downloads_looking)
        FolderKind.DOWNLOADED_BOOKS -> stringResource(Res.string.status_books_looking)
        null -> stringResource(Res.string.status_retrying, mark.name)
    }

    ServerIssue.FOLDER_MISSING -> folderMissingText(mark)
    ServerIssue.SIGN_IN -> stringResource(Res.string.status_sign_in, mark.name)
    ServerIssue.SLOW -> stringResource(Res.string.status_slow, mark.name)
    ServerIssue.UNREACHABLE -> {
        // fork (19 Dec, the user): a refused certificate says why: "Marigold: The server's certificate expired on …"
        // read from the flow, so the row changes once the certificate has been read
        CertificateChecks.problems.collectAsState().value
        val certificate = CertificateChecks.of(mark.url)
        when {
            certificate != null ->
                stringResource(Res.string.status_certificate, mark.name, certificateWords(certificate))
            downloadsStandIn -> stringResource(Res.string.status_unreachable_downloads, mark.name)
            else -> stringResource(Res.string.status_unreachable, mark.name)
        }
    }
}

@Composable
private fun folderMissingText(mark: ServerMark): String = when {
    mark.noLeave && mark.folder == FolderKind.DOWNLOADS -> stringResource(Res.string.status_downloads_no_leave)
    mark.noLeave -> stringResource(Res.string.status_folder_no_leave, mark.name)
    else -> folderGoneText(mark)
}

@Composable
private fun folderGoneText(mark: ServerMark): String = when (mark.folder) {
    FolderKind.DOWNLOADS -> stringResource(Res.string.status_downloads_missing)
    FolderKind.DOWNLOADED_BOOKS -> pluralStringResource(Res.plurals.status_books_missing, mark.books, mark.books)
    else -> stringResource(Res.string.status_folder_missing, mark.name)
}

/**
 * The message that rises once a server is decided unreachable: its coloured mark, what happened and Details (the
 * bud's card). Several at once: one message naming them together. Goes by itself after a few seconds; the still bud
 * and its mark keep saying it.
 */
@Composable
fun StatusMessage(status: BudStatus, modifier: Modifier = Modifier) {
    // here as it is wherever the bud's card is, also on the screens opened over the main one
    status.missingDownloads?.let { MissingDownloadsDialog(it) }
    val choosing = status.choosingAgain
    if (choosing != null && status.chooseAgain != null) {
        ChooseFolderAgainFlow(choosing, status.chooseAgain) { status.choosingAgain = null }
    }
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
    // folders, alone or with servers at the same moment
    named.size == 1 && named.single().folder != null -> folderMissingText(named.single())
    named.all { it.folder != null && it.folder != FolderKind.DOWNLOADED_BOOKS } ->
        pluralStringResource(Res.plurals.status_toast_folders, named.size, named.size)
    named.any { it.folder != null } -> 
        pluralStringResource(Res.plurals.status_toast_problems, named.size, named.size)
    named.size == 1 && named.single().shown && showingDownloads ->
        stringResource(Res.string.status_unreachable_downloads, named.single().name)

    named.size == 1 -> stringResource(Res.string.status_unreachable, named.single().name)
    named.size == 2 -> stringResource(
        Res.string.status_unreachable,
        stringResource(Res.string.servers_and, named[0].name, named[1].name),
    )

    else -> pluralStringResource(Res.plurals.status_toast_several, named.size, named.size)
}

/** The message for the screens opened over the main screen, while one of them shows a bud (see [RootBudStatus]). */
@Composable
fun RootStatusMessage(root: RootBudStatus, modifier: Modifier = Modifier) {
    val status = root.status ?: return
    if (root.budsOnScreen > 0) StatusMessage(status, modifier)
}
