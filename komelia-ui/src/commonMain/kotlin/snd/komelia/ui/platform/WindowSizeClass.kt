// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class WindowSizeClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
    FULL;

    companion object {
        fun fromDp(size: Dp): WindowSizeClass {
            return when {
                size < 600.dp -> COMPACT
                size < 840.dp -> MEDIUM
                size < 1200.dp -> EXPANDED
                else -> FULL
            }
        }

        /**
         * fork: the window height. COMPACT is under 480 dp (Material's short-window limit): a phone on its side,
         * which gets the side rail and the small cover. Under 600 dp, the width limit, also caught tablets on
         * their side (a 1200 px tall screen at 240 dpi is 500 dp) and gave them the phone layout.
         */
        fun fromHeightDp(size: Dp): WindowSizeClass {
            return when {
                size < 480.dp -> COMPACT
                size < 840.dp -> MEDIUM
                size < 1200.dp -> EXPANDED
                else -> FULL
            }
        }
    }
}
