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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.alpha
import snd.komelia.settings.model.BadgeLook
import snd.komelia.settings.model.BadgePosition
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

/** Settings > Appearance > Badge position and Badges (solid, see-through, off). */
data class BadgeStyle(val position: BadgePosition = BadgePosition.SPLIT, val look: BadgeLook = BadgeLook.SOLID)

val LocalBadgeStyle = staticCompositionLocalOf { BadgeStyle() }

/**
 * Every cover's badges, placed by [LocalBadgeStyle]: the on-device badges ([device]) and the reading ones
 * ([reading]: unread count, read button). Split = device top left, reading top right; Left / Right = both stacked
 * in that corner. See-through lets the cover show through; Off draws none.
 */
@Composable
fun BoxScope.CoverBadges(
    device: (@Composable RowScope.() -> Unit)?,
    reading: (@Composable RowScope.() -> Unit)?,
) {
    val style = LocalBadgeStyle.current
    if (style.look == BadgeLook.OFF || (device == null && reading == null)) return
    val alpha = if (style.look == BadgeLook.SEE_THROUGH) 0.7f else 1f
    Box(Modifier.matchParentSize().alpha(alpha)) {
        when (style.position) {
            BadgePosition.SPLIT -> {
                if (device != null) Row(Modifier.align(Alignment.TopStart), content = device)
                if (reading != null) Row(Modifier.align(Alignment.TopEnd), content = reading)
            }

            BadgePosition.LEFT, BadgePosition.RIGHT -> {
                val left = style.position == BadgePosition.LEFT
                Column(
                    modifier = Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd),
                    horizontalAlignment = if (left) Alignment.Start else Alignment.End,
                ) {
                    if (device != null) Row(content = device)
                    // badges carry their own 6dp padding; pull the second row closer
                    if (reading != null) Row(
                        modifier = if (device != null) Modifier.offset(y = (-8).dp) else Modifier,
                        content = reading,
                    )
                }
            }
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

/** Small open-book button in a card's top-right corner: opens the reader directly. */
@Composable
fun QuickReadButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .size(CardBadgeSize)
            .background(cardAccent(), CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape)
            .clickable(onClick = onClick),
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
