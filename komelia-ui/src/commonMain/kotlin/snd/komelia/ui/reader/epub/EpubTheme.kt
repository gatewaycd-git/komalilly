// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.epub

import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import snd.komelia.ui.Theme

internal fun Color.hex(): String {
    fun ch(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
    return "#" + ch(red) + ch(green) + ch(blue)
}

/** The colours the Komga EPUB reader applies to its Vuetify theme (window.getAppTheme). */
fun epubThemeJson(theme: Theme): JsonObject {
    val s = theme.colorScheme
    return buildJsonObject {
        put("dark", theme.type == Theme.ThemeType.DARK)
        put("primary", s.primary.hex())
        put("onPrimary", s.onPrimary.hex())
        put("background", s.background.hex())
        put("surface", s.surfaceContainerLow.hex())
        put("onSurface", s.onSurface.hex())
        put("surfaceVariant", s.surfaceVariant.hex())
        put("onSurfaceVariant", s.onSurfaceVariant.hex())
    }
}
