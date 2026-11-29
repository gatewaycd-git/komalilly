// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_badge
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_show
import org.jetbrains.compose.resources.stringResource
import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komelia.ui.common.looks.lookColour
import snd.komelia.ui.library.LocalLibraryKinds

/** Troubles that need the user (a server whose list is being fetched doesn't). */
fun needingAttention(troubles: Map<String, Trouble>): Map<String, Trouble> =
    troubles.filterValues { it != Trouble.GETTING_ITS_LIST }

/** Says which servers' trouble is new, so the hidden sidebar's button flashes once for it and not again. */
class NewTroubles {
    private var known: Map<String, Trouble> = emptyMap()

    fun update(troubles: Map<String, Trouble>): List<String> {
        val attention = needingAttention(troubles)
        val new = attention.filter { (server, trouble) -> known[server] != trouble }.keys.sorted()
        known = attention
        return new
    }
}

/**
 * The square that slides the sidebar in and out. While it is hidden and a server needs attention it has a red badge;
 * when that begins it flashes three times in the server's colour (several servers take turns).
 */
@Composable
fun SidebarButton(
    hidden: Boolean,
    troubles: Map<String, Trouble>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (hidden) Res.string.sidebar_show else Res.string.sidebar_hide)
    val error = MaterialTheme.colorScheme.error
    val newTroubles = remember { NewTroubles() }
    val flash = remember { Animatable(0f) }
    val attention = needingAttention(troubles)
    var flashColour by remember { mutableStateOf(error) }
    val servers = LocalLibraryKinds.current.servers
    LaunchedEffect(attention) {
        val new = newTroubles.update(attention)
        flash.snapTo(0f)
        // with the sidebar open it is seen there
        if (hidden && new.isNotEmpty()) repeat(maxOf(FLASHES, new.size)) { turn ->
            val server = servers.firstOrNull { it.url == new[turn % new.size] }
            flashColour = server?.let { lookColour(it.colour, it.id.value) } ?: error
            flash.animateTo(1f, tween(FLASH_MILLIS))
            flash.animateTo(0f, tween(FLASH_MILLIS))
        }
    }
    IconButton(onClick = onClick, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(34.dp).drawBehind {
                drawRoundRect(flashColour.copy(alpha = flash.value), cornerRadius = CornerRadius(8.dp.toPx()))
            },
        ) {
            Icon(if (hidden) SidebarHiddenIcon else SidebarShownIcon, label)
            if (hidden && attention.isNotEmpty()) {
                val badge = stringResource(Res.string.sidebar_badge)
                Box(
                    Modifier.align(Alignment.TopEnd).offset((-2).dp, 2.dp).size(11.dp)
                        .border(2.dp, MaterialTheme.colorScheme.surfaceDim, CircleShape)
                        .background(error, CircleShape)
                        .semantics { contentDescription = badge }
                )
            }
        }
    }
}

private const val FLASHES = 3
private const val FLASH_MILLIS = 350

private fun sidebarIcon(filled: Boolean): ImageVector =
    ImageVector.Builder(
        name = if (filled) "SidebarShown" else "SidebarHidden",
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).path(
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
    ) {
        // the frame, with rounded corners
        moveTo(6f, 4f)
        lineTo(18f, 4f)
        curveTo(19.66f, 4f, 21f, 5.34f, 21f, 7f)
        lineTo(21f, 17f)
        curveTo(21f, 18.66f, 19.66f, 20f, 18f, 20f)
        lineTo(6f, 20f)
        curveTo(4.34f, 20f, 3f, 18.66f, 3f, 17f)
        lineTo(3f, 7f)
        curveTo(3f, 5.34f, 4.34f, 4f, 6f, 4f)
        close()
        // the page's part of it, left open
        moveTo(10.6f, 5.7f)
        lineTo(18f, 5.7f)
        curveTo(18.72f, 5.7f, 19.3f, 6.28f, 19.3f, 7f)
        lineTo(19.3f, 17f)
        curveTo(19.3f, 17.72f, 18.72f, 18.3f, 18f, 18.3f)
        lineTo(10.6f, 18.3f)
        close()
        // and the sidebar's, when it's hidden
        if (!filled) {
            moveTo(8.9f, 5.7f)
            lineTo(8.9f, 18.3f)
            lineTo(6f, 18.3f)
            curveTo(5.28f, 18.3f, 4.7f, 17.72f, 4.7f, 17f)
            lineTo(4.7f, 7f)
            curveTo(4.7f, 6.28f, 5.28f, 5.7f, 6f, 5.7f)
            close()
        }
    }.build()

private val SidebarShownIcon = sidebarIcon(filled = true)
private val SidebarHiddenIcon = sidebarIcon(filled = false)
