// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.settings.model

/**
 * The card size setting (Appearance > Card width), chosen as covers per row on each screen. Two saved values,
 * so that a screen change (rotation, another device) can keep either:
 * - [position]: where the count stands between the smallest covers (0) and the largest (1); the default mode keeps
 *   this, so covers stay about the same size and a wider screen shows more of them.
 * - [count]: covers per row; kept instead when [keepCount] is on (Experimental), as long as the screen fits it.
 * Both are null until a count is first picked; until then [legacyWidth], the width older versions saved, decides.
 */
data class CardSizing(
    val position: Float?,
    val count: Int?,
    val keepCount: Boolean,
    val legacyWidth: Int,
)
