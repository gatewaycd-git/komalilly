// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.platform

import androidx.compose.runtime.Composable

/** Whether the device asks for no animations (Android: "Remove animations"); moving things then stay still. */
@Composable
expect fun reducedMotion(): Boolean
