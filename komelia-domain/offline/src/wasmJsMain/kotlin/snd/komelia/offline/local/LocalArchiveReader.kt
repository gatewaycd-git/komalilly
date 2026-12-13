// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import io.github.vinceglb.filekit.PlatformFile

/** The web app has no local libraries. */
actual class LocalArchiveReader actual constructor(passwords: ArchivePasswords) {
    actual fun opensWith(file: PlatformFile, password: String): Boolean = false
    actual fun entries(file: PlatformFile): List<ArchiveEntry> = emptyList()
    actual fun read(file: PlatformFile, entryName: String): ByteArray? = null
    actual fun readAll(file: PlatformFile, entryNames: Set<String>): Map<String, ByteArray> = emptyMap()
}
