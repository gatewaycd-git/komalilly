// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.alpha
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgePosition
import snd.komelia.settings.model.BadgeKind
import snd.komelia.settings.model.ThemeSettings
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * One set of cover badges for every card, in one accent colour:
 * - top left: on this device (white circle with a tablet; red when the downloaded copy is outdated)
 * - top right: open-book button to read right away; reading status is written under the title
 *   ("New" / "Read"), in progress shows the thin bar
 * - series: unread books as a rounded orange pill, top right
 */

private val badgeBackground = Color.Black.copy(alpha = 0.8f)

/**
 * Settings > Appearance > Badge position: Split / left / right, the badges in the order in use, and each one's look.
 */
data class BadgeStyle(
    val position: BadgePosition = BadgePosition.SPLIT,
    val order: List<BadgeKind> = ThemeSettings.DEFAULT_BADGE_ORDER_SPLIT,
    val looks: Map<BadgeKind, BadgeLook> = emptyMap(),
) {
    constructor(theme: ThemeSettings) : this(theme.badgePosition, theme.badgeOrder, theme.badgeLooks)

    fun look(kind: BadgeKind) = looks[kind] ?: BadgeLook.SOLID

    /** Which corner the badge at [index] of [order] goes to: alternating with Split, else the one corner. */
    fun isLeft(index: Int) = when (position) {
        BadgePosition.SPLIT -> index % 2 == 0
        BadgePosition.LEFT -> true
        BadgePosition.RIGHT -> false
    }
}

val LocalBadgeStyle = staticCompositionLocalOf { BadgeStyle() }

/**
 * A cover's badges ([badges]: the ones this cover has), placed by [LocalBadgeStyle]: in the badge order, each in its
 * corner from the top. With Split the order alternates left, right, left, right, and a badge keeps its corner even
 * when the cover lacks one before it. See-through badges let the cover show through; Off ones aren't drawn.
 */
@Composable
fun BoxScope.CoverBadges(badges: Map<BadgeKind, @Composable () -> Unit>) {
    if (badges.isEmpty()) return
    val style = LocalBadgeStyle.current
    val placed = style.order.withIndex()
        .filter { (_, kind) -> kind in badges && style.look(kind) != BadgeLook.OFF }
    if (placed.isEmpty()) return
    Box(Modifier.matchParentSize()) {
        BadgeStack(placed.filter { style.isLeft(it.index) }.map { it.value }, badges, style, left = true)
        BadgeStack(placed.filterNot { style.isLeft(it.index) }.map { it.value }, badges, style, left = false)
    }
}

@Composable
private fun BoxScope.BadgeStack(
    kinds: List<BadgeKind>,
    badges: Map<BadgeKind, @Composable () -> Unit>,
    style: BadgeStyle,
    left: Boolean,
) {
    if (kinds.isEmpty()) return
    Column(
        modifier = Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd),
        horizontalAlignment = if (left) Alignment.Start else Alignment.End,
    ) {
        kinds.forEachIndexed { i, kind ->
            val alpha = if (style.look(kind) == BadgeLook.SEE_THROUGH) 0.7f else 1f
            // badges carry their own 6dp padding; pull each one after the first closer
            Box(Modifier.offset(y = (-8 * i).dp).alpha(alpha)) { badges.getValue(kind)() }
        }
    }
}

/** The one accent used by reading badges and progress bars. */
@Composable
fun cardAccent() = MaterialTheme.colorScheme.tertiary

/** fork: one size for every badge and button on a cover, so the corners match */
val CardBadgeSize = 30.dp

@Composable
fun DownloadedBadge(outdated: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(CardBadgeSize)
            .background(if (outdated) MaterialTheme.colorScheme.error else Color.White, CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.TabletAndroid,
            contentDescription = null,
            tint = if (outdated) MaterialTheme.colorScheme.onError else Color.Black,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Series cards: how many of the series' books are on this device - the downloaded badge's tablet with the count on
 * its screen.
 */
@Composable
fun DownloadedCountBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(CardBadgeSize)
            .background(Color.White, CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        // a little tablet: dark body, the count on its screen
        Box(
            modifier = Modifier.size(width = 18.dp, height = 23.dp)
                .background(Color(0xFF1C1C1C), cornerShape(3.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (count > 99) "99" else count.toString(),
                color = Color.White,
                fontSize = if (count > 9) 9.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 11.sp,
                maxLines = 1,
            )
        }
    }
}

/**
 * Series cards: a book of the series is downloading - the white badge with a download arrow and the book's
 * progress as a ring. [progress] null: its books are waiting (for Wi-Fi, or their turn), no ring.
 */
@Composable
fun DownloadingBadge(progress: Float?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(CardBadgeSize)
            .background(Color.White, CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Download,
            contentDescription = null,
            tint = if (progress == null) Color.Black.copy(alpha = 0.55f) else Color.Black,
            modifier = Modifier.size(17.dp),
        )
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = cardAccent(),
                trackColor = Color.Black.copy(alpha = 0.15f),
                strokeWidth = 3.dp,
                gapSize = 0.dp,
                modifier = Modifier.size(CardBadgeSize - 3.dp),
            )
        }
    }
}

@Composable
fun UnreadBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(8.dp)
            .size(12.dp)
            .background(cardAccent(), CircleShape)
            .border(1.5.dp, Color.Black.copy(alpha = 0.5f), CircleShape)
    )
}

@Composable
fun ReadBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.padding(6.dp).size(CardBadgeSize).background(badgeBackground, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun UnreadCountBadge(count: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .height(CardBadgeSize)
            .widthIn(min = CardBadgeSize)
            .background(cardAccent(), RoundedCornerShape(50))
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$count",
            color = MaterialTheme.colorScheme.onTertiary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** fork: the read badge drawn only (Appearance's samples): nothing to tap, no ripple, even when shown as Off. */
@Composable
fun QuickReadBadgeSample(modifier: Modifier = Modifier) = QuickReadButton(null, modifier)

/** Small open-book button in a card's top-right corner: opens the reader directly ([onClick] null: not a button). */
@Composable
fun QuickReadButton(onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(CardBadgeSize)
            .background(cardAccent(), CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiary,
            modifier = Modifier.size(19.dp),
        )
    }
}
