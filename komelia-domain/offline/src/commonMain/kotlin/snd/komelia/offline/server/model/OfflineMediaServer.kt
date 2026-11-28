// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server.model

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@JvmInline
@Serializable
value class OfflineMediaServerId(val value: String)

data class OfflineMediaServer(
    @OptIn(ExperimentalUuidApi::class)
    val id: OfflineMediaServerId = OfflineMediaServerId(Uuid.generateV4().toHexDashString()),
    val url: String,
    /** The name you gave this server (several servers, step 1), or null: then its address is shown. */
    val name: String? = null,
    /** Its colour (ARGB), or null: then a colour of its own is worked out from its id. */
    val colour: Long? = null,
    /** The account last signed in to on this server, kept so switching back needs no password. */
    val username: String? = null,
    /** Whether a sign-in is kept for this server. */
    val signedIn: Boolean = false,
    val lastUsedDate: Instant? = null,
    /** When this server's downloads' details were last refreshed (V16: one date for every server before). */
    val dataSyncDate: Instant? = null,
    /** Reading progress changed since then is still to be sent to this server. */
    val readProgressSyncDate: Instant? = null,
    /** Whether plain http:// may be used for this server; null until chosen for it (V17). */
    val plainHttpAllowed: Boolean? = null,
)