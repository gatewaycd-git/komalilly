// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.color.view

import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import snd.komelia.color.ColorChannel
import snd.komelia.color.ColorChannel.BLUE
import snd.komelia.color.ColorChannel.GREEN
import snd.komelia.color.ColorChannel.RED
import snd.komelia.color.ColorChannel.VALUE
import snd.komelia.color.HistogramPaths

@Composable
fun Tooltip(text: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, 5.dp),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
        content = content
    )

}

// fork: one rule instead of four lists: the other channels underneath (value, red, green, blue), the picked one
// on top and stronger (blue used 0.6 here and the others 0.7; all 0.7 now)
fun histogramDrawOrder(
    selectedChannel: ColorChannel,
    histogramPathData: HistogramPaths,
): List<Pair<Path, Color>> {
    val layers = listOf(
        Triple(VALUE, histogramPathData.color, Color(100, 100, 100, 86)),
        Triple(RED, histogramPathData.red, Color(150, 15, 15, 86)),
        Triple(GREEN, histogramPathData.green, Color(15, 150, 15, 86)),
        Triple(BLUE, histogramPathData.blue, Color(15, 15, 150, 86)),
    )
    val underneath = layers.filter { (channel, _, _) -> channel != selectedChannel }
        .mapNotNull { (_, path, color) -> path?.let { it to color } }
    val onTop = layers.first { (channel, _, _) -> channel == selectedChannel }
        .let { (_, path, color) -> path?.let { it to color.copy(alpha = 0.7f) } }
    return underneath + listOfNotNull(onTop)
}
