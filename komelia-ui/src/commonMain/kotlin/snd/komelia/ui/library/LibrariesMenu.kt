// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** Opens the library picker (the libraries drawer); provided by MainScreen. */
val LocalOpenLibrariesMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Hamburger at the top of Browse that picks the library. */
@Composable
fun LibrariesMenuButton() {
    val openMenu = LocalOpenLibrariesMenu.current ?: return
    IconButton(onClick = openMenu) { Icon(Icons.Rounded.Menu, contentDescription = null) }
}
