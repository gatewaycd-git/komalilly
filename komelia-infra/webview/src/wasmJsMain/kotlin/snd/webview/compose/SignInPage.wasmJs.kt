// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

actual fun signInPageIsAvailable() = false

@Composable
actual fun SignInPage(
    address: String,
    portalCookies: Map<String, Map<String, String>>,
    onEvent: (SignInPageEvent) -> Unit,
    control: SignInPageControl,
    isCovered: Boolean,
    modifier: Modifier,
) = Unit
