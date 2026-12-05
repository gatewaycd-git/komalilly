// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

import snd.komelia.formatDecimal

private val UNITS = listOf("KiB", "MiB", "GiB", "TiB")

/**
 * A file size in the unit that suits it, with one decimal: "512 B", "48.0 KiB", "12.3 MiB", "1.5 GiB". A small
 * download said "0.0 MiB" (and offered to "Free 0.0 MiB") when every size was in MiB.
 */
fun readableSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var value = bytes.toFloat() / 1024
    var unit = 0
    while (value >= 1024 && unit < UNITS.lastIndex) {
        value /= 1024
        unit++
    }
    return "${value.formatDecimal(1)} ${UNITS[unit]}"
}
