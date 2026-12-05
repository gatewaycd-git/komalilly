// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_almost_there
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_hold_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_taking_longer
import org.jetbrains.compose.resources.StringResource

/**
 * The stages of the wait, by breaths: words change only at the low point of one (about 6 s, 15 s, 36 s). Hold on,
 * then almost there, and only then that it's taking longer than usual (the user's order, 5 Dec).
 */
internal enum class WaitStage(val words: StringResource?) {
    HOLD_ON(Res.string.startup_hold_on),
    ALMOST_THERE(Res.string.startup_almost_there),
    TAKING_LONGER(Res.string.startup_taking_longer),
    CANT_REACH(null);

    companion object {
        // breaths of 4.2 s, the first low point half a breath in: about 6 s, 15 s and 36 s
        private const val ALMOST_THERE_AT = 2
        private const val TAKING_LONGER_AT = 4
        private const val CANT_REACH_AT = 9

        fun after(breaths: Int): WaitStage = when {
            breaths < 0 -> HOLD_ON
            breaths >= CANT_REACH_AT -> CANT_REACH
            breaths >= TAKING_LONGER_AT -> TAKING_LONGER
            breaths >= ALMOST_THERE_AT -> ALMOST_THERE
            else -> HOLD_ON
        }
    }
}

/**
 * How strongly the words under the bud show, at [phase] of breath [breaths] (the bud at [level]). None until the
 * bud's first low point. Words that are new fade in from nothing as the bud breathes in; words about to change (or to
 * give way to "Can't reach your server") fade out to nothing as it breathes out, so they change unseen at the low
 * point. In between they fade with the bud, a little less deep.
 */
internal fun wordsAlpha(breaths: Int, phase: Float, level: Float): Float {
    val shown = WaitStage.after(breaths)
    val new = breaths == 1 || WaitStage.after(breaths - 1) != shown
    val leaving = WaitStage.after(breaths + 1) != shown
    return when {
        breaths == 0 -> 0f
        phase < 0.5f && new -> level
        phase >= 0.5f && leaving -> level
        else -> 0.25f + 0.75f * level
    }
}
