// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import snd.komelia.ui.common.components.RoundIconButton
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_close
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.platform.BackPressHandler
import snd.webview.compose.SignInPage
import snd.webview.compose.SignInPageControl
import snd.webview.compose.SignInPageEvent

/** The sign-in service's page, under the address it is at: people should see where they type their password. */
@Composable
internal fun LoginPageContent(
    page: LoginPage.Shown,
    checking: Boolean,
    onEvent: (SignInPageEvent) -> Unit,
    onClose: () -> Unit,
) {
    var address by remember(page) { mutableStateOf(page.address) }
    val control = remember(page) { SignInPageControl() }
    BackPressHandler { if (!control.back()) onClose() }

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                siteOf(address),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                // the end of a long name is the part that says whose it is
                overflow = TextOverflow.StartEllipsis,
                modifier = Modifier.weight(1f),
            )
            RoundIconButton(Icons.Default.Close, stringResource(Res.string.dialog_close), onClose)
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            SignInPage(
                address = page.address,
                portalCookies = page.portalCookies,
                onEvent = {
                    if (it is SignInPageEvent.At) address = it.address
                    onEvent(it)
                },
                control = control,
                isCovered = checking,
                modifier = Modifier.fillMaxSize(),
            )
            if (checking) Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        }
    }
}

/** The address without its page; http:// is said, https:// goes without saying. */
internal fun siteOf(address: String): String {
    val site = address.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
    return if (address.startsWith("http://")) "http://$site" else site
}
