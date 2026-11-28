// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.server

import snd.komga.client.sse.KomgaEvent
import snd.komga.client.user.KomgaUser

/** Who is signed in, and on which server: kept together, so one is never taken for the other's. */
data class ServerSignIn(val url: String, val user: KomgaUser)

/** One of a Komga server's live events, with the server it came from. */
data class ServerEvent(val url: String, val event: KomgaEvent)
