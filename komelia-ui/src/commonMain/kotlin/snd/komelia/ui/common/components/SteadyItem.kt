// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import androidx.compose.runtime.Composable

/** One control of a [SteadyRow]. [short] (its icon alone) is shown where the row is too narrow for every text. */
class SteadyItem(val short: (@Composable () -> Unit)? = null, val full: @Composable () -> Unit)
