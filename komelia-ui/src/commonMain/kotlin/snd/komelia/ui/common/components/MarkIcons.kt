// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import snd.komelia.ui.heartbeat.ServerIssue

/*
 * fork: the bud's marks, drawn from Material Symbols Rounded (filled, weight 600; Apache License 2.0), the icons the
 * user picked in the mockup. Each is one shape in the server's colour on a thin dark edge of the same shape, so pale
 * colours (Primrose) stand out on a pale background. The older Material Icons' cloud_off came out hollow and the
 * edge drawn from shifted copies looked smudged.
 */

/** sync: asked again. */
private const val SYNC =
    "M251.87-478q0 41.61 16.15 81.56 16.15 39.96 49.89 74.83l5.48 5.48v-39.91q0-18.7 12.91-31.33Q349.22-4" +
    "00 367.91-400q18.7 0 31.33 12.63 12.63 12.63 12.63 31.33v154.34q0 22.09-15.46 37.55-15.45 15.45-37.5" +
    "4 15.45H205.09q-18.7 0-31.33-12.91-12.63-12.91-12.63-31.61 0-18.69 12.91-31.32 12.92-12.63 31.61-12." +
    "63h46.83l-8.65-8.35q-52.57-49.39-75.27-110.09Q145.87-416.3 145.87-478q0-99.65 52.8-180.96 52.81-81.3" +
    " 140.59-122.87 17.96-9.13 36 1.55 18.04 10.67 24.18 31.76 5.56 20.09-2.48 39.32-8.05 19.24-26.57 29." +
    "5-54.04 30.31-86.28 83.98-32.24 53.68-32.24 117.72Zm456.26-4q0-41.61-16.15-81.56-16.15-39.96-49.89-7" +
    "4.83l-5.48-5.48v39.91q0 18.7-12.63 31.33Q611.35-560 592.65-560q-18.69 0-31.61-12.91-12.91-12.92-12.9" +
    "1-31.61V-758.3q0-22.09 15.46-37.55 15.45-15.45 37.54-15.45h153.78q18.7 0 31.33 12.63 12.63 12.63 12." +
    "63 31.32 0 18.7-12.63 31.61t-31.33 12.91h-47.39l8.65 8.35q50.7 51.26 74.33 111.02Q814.13-543.7 814.1" +
    "3-482q0 99.65-52.8 180.96-52.81 81.3-140.59 122.87-17.96 9.13-36-1.55-18.04-10.67-24.18-31.76-5.56-2" +
    "0.09 2.48-39.32 8.05-19.24 26.57-29.5 54.04-30.31 86.28-83.98 32.24-53.68 32.24-117.72Z"

/** key: sign in again. */
private const val KEY =
    "M280-360q-50 0-85-35t-35-85q0-50 35-85t85-35q50 0 85 35t35 85q0 50-35 85t-85 35Zm0 137.52q80.96 0 14" +
    "7.48-45.98 66.52-45.97 93.78-123.06h10.61l38.43 39q8.27 7.69 17.81 11.04 9.54 3.35 19.8 3.35 10.26 0" +
    " 19.53-3.35 9.26-3.35 17.52-11.61L693-401.13l57 49.35q8.26 7.26 17.74 10.89 9.48 3.63 19.74 3.19 10." +
    "26-.43 19.3-4.21 9.05-3.79 16.87-12.05l83.22-89.43q7.83-8.26 11.17-17.52 3.35-9.26 3.35-19.52 0-10.2" +
    "7-3.56-19.59-3.57-9.33-11.39-17.15l-36.48-35.92q-7.7-7.69-17.18-11.54-9.48-3.85-20.3-3.85H520.7q-24." +
    "57-73.09-90.16-121.06-65.58-47.98-150.54-47.98-107.35 0-182.44 75.08Q22.48-587.35 22.48-480q0 106.78" +
    " 75.37 182.15T280-222.48Z"

/** cloud_off: can't be reached. */
private const val CLOUD_OFF =
    "M260-140.78q-99.35 0-168.44-69.09-69.08-69.09-69.08-168.43 0-79.27 48.91-144.64 48.91-65.36 126.74-8" +
    "2.93 1.87-4.61 3.17-11.54 1.31-6.94 3.18-11.98L70.43-764q-12.69-12.7-12.41-30.83.28-18.13 12.98-30.8" +
    "2 12.7-12.7 30.83-12.7t30.82 12.7L831.3-127q12.7 12.7 12.64 30.61-.07 17.91-13.2 31.04-12.7 12.7-30." +
    "61 12.92-17.91.21-31.04-12.48l-76.87-75.87H260Zm615.87-55.09-565.74-565.3q35-26.27 79.3-40.46 44.31-" +
    "14.2 90.57-14.2 119.83 0 205 82.35t91.39 201.61q70.7 14.22 115.92 68.83 45.21 54.61 45.21 126.43 0 4" +
    "2.39-17.54 79.85-17.54 37.46-44.11 60.89Z"

/** hourglass: answers slowly. */
private const val HOURGLASS =
    "M160-80v-80h80v-120q0-61 28.5-114.5T348-480q-51-32-79.5-85.5T240-680v-120h-80v-80h640v80h-80v120q0 61-28.5 " +
    "114.5T612-480q51 32 79.5 85.5T720-280v120h80v80H160Z"

/** folder_off: a folder on the device is missing. */
private const val FOLDER_OFF =
    "M808.61-271.17 341.43-738.35q-22.39-22.39-10.19-51.63 12.19-29.24 43.72-29.24 9.69 0 18.04 3.28 8.35" +
        " 3.29 15.48 10.42l74.78 74.78h309.96q44.3 0 75.15 30.85 30.85 30.85 30.85 75.15v316.09q0 35.48-32.7 " +
        "49.08-32.69 13.61-57.91-11.6ZM166.78-140.78q-44.3 0-75.15-30.85-30.85-30.85-30.85-75.15v-466.44q0-39" +
        ".78 25.48-68.93 25.48-29.15 63.57-34.81l103.74 103.74H129.7l-82.74-82.74q-12.7-12.69-12.92-30.61-.21" +
        "-17.91 12.92-31.04 12.69-12.69 31.1-12.69 18.42 0 31.11 12.69l749 749q13.13 13.13 12.63 30.83-.5 17." +
        "69-13.63 30.82-13.13 12.7-30.82 12.92-17.7.21-30.83-12.92l-93.82-93.82H166.78Z"

/** Room round the shape for its edge, in the icons' units (24 dp = 960). */
private const val PAD = 60f
private const val GLYPH = 960f

private fun ServerIssue.pathData(): String = when (this) {
    ServerIssue.RETRYING -> SYNC
    ServerIssue.SIGN_IN -> KEY
    ServerIssue.UNREACHABLE -> CLOUD_OFF
    ServerIssue.SLOW -> HOURGLASS
    ServerIssue.FOLDER_MISSING -> FOLDER_OFF
}

/**
 * The mark for [issue] in [colour] with an [edge]-coloured outline [edgeWidth] wide outside it, drawn [size] across
 * (the edge included).
 */
fun markVector(issue: ServerIssue, colour: Color, edge: Color, size: Dp, edgeWidth: Dp): ImageVector {
    val nodes = addPathNodes(issue.pathData())
    val viewport = GLYPH + 2 * PAD
    // a stroke is drawn half outside the shape: twice the edge, in the icon's units
    val stroke = 2 * edgeWidth.value * viewport / size.value
    return ImageVector.Builder(
        name = "mark_${issue.name}",
        defaultWidth = size,
        defaultHeight = size,
        viewportWidth = viewport,
        viewportHeight = viewport,
    )
        .addGroup(translationX = PAD, translationY = GLYPH + PAD)
        .addPath(
            pathData = nodes,
            fill = SolidColor(edge),
            stroke = SolidColor(edge),
            strokeLineWidth = stroke,
            strokeLineJoin = StrokeJoin.Round,
        )
        .addPath(pathData = nodes, fill = SolidColor(colour))
        .clearGroup()
        .build()
}
