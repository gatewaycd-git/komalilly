// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** fork (19 Dec): each server's clock, from the Date of its answers. */
class ServerClocksTest {
    private val deviceTime = Instant.parse("2026-12-19T12:00:00Z")
    private val clocks = ServerClocks { deviceTime }

    @Test
    fun aServerThreeHoursAheadIsSeenSo() {
        clocks.heard(Url("https://komga.example/api/v1/books"), "Sat, 19 Dec 2026 15:00:00 GMT")
        assertEquals(3.hours, clocks.offset("https://komga.example"))
        assertEquals(3.hours, clocks.offset("https://komga.example:443/"), "the same server, however written")
    }

    @Test
    fun aFewSecondsAreTakenAsNone() {
        clocks.heard(Url("http://127.0.0.1:25601/api"), "Sat, 19 Dec 2026 12:00:40 GMT")
        assertEquals(Duration.ZERO, clocks.offset("http://127.0.0.1:25601"))
    }

    @Test
    fun anotherServerOrNoDateIsNone() {
        clocks.heard(Url("http://a.example/"), "Sat, 19 Dec 2026 15:00:00 GMT")
        clocks.heard(Url("http://b.example/"), null)
        clocks.heard(Url("http://c.example/"), "not a date")
        assertEquals(Duration.ZERO, clocks.offset("http://b.example"))
        assertEquals(Duration.ZERO, clocks.offset("http://c.example"))
        assertEquals(Duration.ZERO, clocks.offset("not an address"))
        assertEquals(3.hours, clocks.offset("http://a.example"))
    }

    @Test
    fun theNewestAnswerCounts() {
        clocks.heard(Url("http://a.example/"), "Sat, 19 Dec 2026 15:00:00 GMT")
        clocks.heard(Url("http://a.example/"), "Sat, 19 Dec 2026 11:00:00 GMT")
        assertEquals((-1).hours, clocks.offset("http://a.example"))
        assertEquals(true, clocks.offset("http://a.example") < 0.seconds)
    }
}
