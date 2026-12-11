// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator

/**
 * fork (10 Dec): the navigator of the whole screen, however deep this one is: Settings is a tab inside the app since
 * 10 Dec, and on a tablet its pages are in a pane inside that, so one step up ([Navigator.parent]) is no longer it.
 */
val Navigator.topmost: Navigator get() = generateSequence(this) { it.parent }.last()

/** Shows [screen], unless it is the one already shown: opening it again would end what it is doing. */
fun Navigator.openSection(screen: Screen) {
    if (lastItemOrNull?.key != screen.key) replaceAll(screen)
}
