// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings

import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator

/** Shows [screen], unless it is the one already shown: opening it again would end what it is doing. */
fun Navigator.openSection(screen: Screen) {
    if (lastItemOrNull?.key != screen.key) replaceAll(screen)
}
