// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * A library both the system and the app bring. One program can only use one of it, and what was built for a newer one
 * doesn't load with an older one: the newer of the two goes first and the other isn't loaded.
 */
class LinuxLibrary(
    private val bundledVersion: Int,
    /** The system's file with its version, as the real file behind the links is named. */
    private val fileName: Regex,
    private val versionOf: (Int) -> Int = { it },
) {
    val useBundled: Boolean by lazy { useBundled(systemVersion(systemFolders)) }

    /** Without it on the system nothing there needs it. */
    fun useBundled(systemVersion: Int?): Boolean = systemVersion == null || systemVersion < bundledVersion

    fun versionIn(name: String): Int? = fileName.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()?.let(versionOf)

    fun systemVersion(folders: List<Path>): Int? = folders.filter { it.isDirectory() }
        .flatMap { folder -> filesIn(folder).mapNotNull { versionIn(it.name) } }
        .maxOrNull()

    private fun filesIn(folder: Path): List<Path> = try {
        Files.newDirectoryStream(folder, "lib*.so*").use { it.toList() }
    } catch (ignored: IOException) {
        emptyList()
    }

    companion object {
        /** libvips uses it, and the system's WebKitGTK (the EPUB reader). 2.88 is third_party/glib; 0.8000 is 2.80. */
        val GLIB = LinuxLibrary(
            bundledVersion = 88,
            fileName = Regex("""libglib-2\.0\.so\.0\.(\d+)\.\d+"""),
            versionOf = { it / 100 },
        )

        /** GCC 14's: what the native libraries are built with. Debian 12 has GCC 12's. */
        val CXX = LinuxLibrary(bundledVersion = 33, fileName = Regex("""libstdc\+\+\.so\.6\.0\.(\d+)"""))

        private val systemFolders: List<Path> = listOf(
            "/usr/lib/x86_64-linux-gnu", "/usr/lib/aarch64-linux-gnu", "/lib/x86_64-linux-gnu",
            "/lib/aarch64-linux-gnu", "/usr/lib64", "/lib64", "/usr/lib", "/lib", "/run/current-system/sw/lib",
        ).map { Path(it) }
    }
}
