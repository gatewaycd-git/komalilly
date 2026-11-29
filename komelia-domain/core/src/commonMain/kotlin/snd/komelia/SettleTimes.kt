// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import kotlin.time.Duration

/** How long [settled] waits: for [quiet] without another change, and [atMost] from the first. */
data class SettleTimes(val quiet: Duration, val atMost: Duration)
