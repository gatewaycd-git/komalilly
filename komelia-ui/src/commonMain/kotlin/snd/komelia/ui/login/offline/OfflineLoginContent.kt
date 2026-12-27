// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login.offline

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import snd.komelia.ui.common.components.TextButton
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_login_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_login_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.offline_login_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.ui.settings.offline.users.RootUserCard
import snd.komelia.ui.settings.offline.users.ServerCard
import snd.komga.client.user.KomgaUserId

@Composable
fun OfflineLoginContent(
    serverUsers: Map<OfflineMediaServer, List<OfflineUser>>,
    loginAs: (KomgaUserId) -> Unit,
    onServerDelete: (OfflineMediaServerId) -> Unit,
    onUserDelete: (KomgaUserId) -> Unit,
    onReturnToLogin: () -> Unit
) {

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        // fork (27 Dec): scrolls when there are many servers, clear of Android's navigation buttons
        modifier = Modifier.navigationBarsPadding().widthIn(max = 600.dp).verticalScroll(rememberScrollState())
    ) {
        // fork: says what this is for: reading the downloads with nobody signed in to the server
        Text(stringResource(Res.string.offline_login_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(Res.string.offline_login_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        for ((server, users) in serverUsers) {
            ServerCard(
                server = server,
                users = users,
                onServerDelete = onServerDelete,
                goOffline = loginAs,
                onUserDelete = onUserDelete,
                expandByDefault = serverUsers.size == 1
            )
        }

        if (serverUsers.size > 1) {
            RootUserCard({ loginAs(OfflineUser.ROOT) })
        }

        TextButton(onClick = onReturnToLogin, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(Res.string.offline_login_back))
        }
    }
}