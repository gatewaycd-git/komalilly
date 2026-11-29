// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The marks of several servers, step 1. A filled colour is something you named (a server, a folder of libraries, a
 * library added on its own); an outlined ring in its colour is a library inside it.
 */

/** A circle in the colour with an icon on it: a card's mark. */
@Composable
fun LookBadge(colour: Color, icon: ImageVector, size: Dp = 36.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(colour),
    ) { Icon(icon, null, tint = OnLookColour, modifier = Modifier.size(size / 2)) }
}

/** A dot: filled for something named, a ring for a library inside it. */
@Composable
fun LookDot(colour: Color, ring: Boolean, size: Dp = 12.dp, modifier: Modifier = Modifier) {
    val shape = modifier.size(size).clip(CircleShape)
    Box(
        if (ring) shape.border(2.5.dp, colour, CircleShape)
        else shape.background(colour)
    )
}

/** A pill: filled with an icon for something named, outlined with a ring for a library inside it. */
@Composable
fun LookPill(
    label: String,
    colour: Color,
    filled: Boolean,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    /** fork: the phone size on series and book pages: less padding, smaller text */
    compact: Boolean = false,
) {
    val shape = CircleShape
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(
                if (filled) Modifier.background(colour, shape)
                else Modifier.background(MaterialTheme.colorScheme.surface, shape).border(1.5.dp, colour, shape)
            )
            .then(
                if (compact) Modifier.padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
                else Modifier.padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
            ),
    ) {
        when {
            icon != null -> Icon(
                icon, null,
                tint = if (filled) OnLookColour else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp),
            )

            !filled -> LookDot(colour, ring = false, size = 8.dp)
        }
        Text(
            label,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (filled) FontWeight.Medium else FontWeight.Normal,
            color = if (filled) OnLookColour else MaterialTheme.colorScheme.onSurface,
        )
    }
}
