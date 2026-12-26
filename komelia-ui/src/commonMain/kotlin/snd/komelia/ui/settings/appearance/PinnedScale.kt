// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.appearance

/** The most of the visible height the pinned preview takes where the settings scroll under it. */
internal const val PINNED_SHARE_MOST = 0.65f

/** Where it doesn't fit that at full size it is drawn smaller, to this share of the height. */
private const val PINNED_SHARE_WHEN_SHRUNK = 0.5f

/** Drawn smaller than this its text is hard to read: before that it takes more of the height, up to the most. */
private const val PINNED_SCALE_READABLE = 0.6f

/** Below this only colors are left to see: it scrolls away instead. That is a phone on its side, never an upright one. */
private const val PINNED_SCALE_MIN = 0.4f

/**
 * How much smaller than it is the preview is drawn while it is pinned; null: it doesn't stay, it scrolls away. All
 * heights in the same unit. [viewport]: what is visible of the page; [smallestWhole]: the preview with its reader strip
 * at its smallest.
 *
 * It gave up at once where half the height would have made it smaller than 0.6. So each time the preview had
 * grown by a line it stopped staying on one more size of phone, and nobody was told (26 Dec: any phone with a 16:9
 * screen). Now it gives way step by step, and PinnedScaleTest holds the phones it has to stay on.
 */
internal fun pinnedScale(viewport: Int, smallestWhole: Int): Float? {
    if (viewport <= 0 || smallestWhole <= 0) return null
    val most = viewport * PINNED_SHARE_MOST / smallestWhole
    if (most >= 1f) return 1f
    val half = viewport * PINNED_SHARE_WHEN_SHRUNK / smallestWhole
    return half.coerceAtLeast(minOf(most, PINNED_SCALE_READABLE)).takeIf { it >= PINNED_SCALE_MIN }
}
