// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.sidebar_show
import org.jetbrains.compose.resources.stringResource

/** The square that slides the sidebar in and out. */
@Composable
fun SidebarButton(
    hidden: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            if (hidden) SidebarHiddenIcon else SidebarShownIcon,
            stringResource(if (hidden) Res.string.sidebar_show else Res.string.sidebar_hide),
        )
    }
}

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
