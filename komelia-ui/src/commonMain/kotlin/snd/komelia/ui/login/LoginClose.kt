// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The X on the sign-in form (27 Dec, the user): back to where the form was opened from, or else into the app without
 * signing in: to the downloads of the account used last, or to this device's own libraries.
 */
fun LoginViewModel.closeForm() {
    // a sign-in still under way would open the app a second time
    if (isSigningIn.value) screenModelScope.coroutineContext.cancelChildren()
    userLoginError.value = null
    screenModelScope.launch {
        when {
            addingFrom.value != null -> cancelAdding()
            canGoOfflineAsCurrentUser.first() -> offlineLogin()
            else -> useThisDevice()
        }
    }
}
