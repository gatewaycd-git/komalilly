// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.jni.DesktopFolders
import java.nio.file.Path

object AppDirectories {
    // fork: folders of its own, not the original Komelia's
    private val dataDirectory: Path = DesktopFolders.data
    val fontDirectory: Path = dataDirectory.resolve("fonts")

    val defaultOfflineLibraryPath: Path = dataDirectory.resolve("offline_libraries")

    private val cachePath: Path = DesktopFolders.temp
    val okHttpCachePath: Path = cachePath.resolve("okHttp")
    val coilCachePath: Path = cachePath.resolve("coil")
    val readerCachePath: Path = cachePath.resolve("reader")

    val databaseDirectory: Path = dataDirectory

    /** What the app kept for ONNX Runtime up to 1.1; see [OnnxLeftovers]. */
    val onnxLeftovers = listOf(
        dataDirectory.resolve("onnxruntime"), dataDirectory.resolve("onnx"), dataDirectory.resolve("mangajanai"),
        cachePath.resolve("reader_upscale"),
    ).map { it.toFile() }
}