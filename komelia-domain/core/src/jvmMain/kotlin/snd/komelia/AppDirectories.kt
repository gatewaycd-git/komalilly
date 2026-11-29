// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.jni.DesktopFolders
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.notExists

object AppDirectories {
    private val mangaJaNaiModelFiles = listOf(
        "2x_MangaJaNai_1200p_V1_ESRGAN_70k.onnx",
        "2x_MangaJaNai_1300p_V1_ESRGAN_75k.onnx",
        "2x_MangaJaNai_1400p_V1_ESRGAN_70k.onnx",
        "2x_MangaJaNai_1500p_V1_ESRGAN_90k.onnx",
        "2x_MangaJaNai_1600p_V1_ESRGAN_90k.onnx",
        "2x_MangaJaNai_1920p_V1_ESRGAN_70k.onnx",
        "2x_MangaJaNai_2048p_V1_ESRGAN_95k.onnx",
    )

    private val mangaJaNaiIllustrationModelFiles = listOf(
        "2x_IllustrationJaNai_V1_ESRGAN_120k.onnx",
        "4x_IllustrationJaNai_V1_ESRGAN_135k.onnx",
    )

    // fork: folders of its own, not the original Komelia's
    private val dataDirectory: Path = DesktopFolders.data
    val onnxRuntimeInstallPath: Path = dataDirectory.resolve("onnxruntime")
    val onnxRuntimeWorkingDir: Path = onnxRuntimeInstallPath.resolve("data")
    private val onnxModelsPath = dataDirectory.resolve("onnx")

    val mangaJaNaiOldInstallPath: Path = dataDirectory.resolve("mangajanai")
    val mangaJaNaiInstallPath: Path = onnxModelsPath.resolve("mangajanai")
    val panelDetectionInstallPath: Path = onnxModelsPath.resolve("panels")
    val panelDetectionModelPath: Path = panelDetectionInstallPath.resolve("rf-detr-med.onnx")
    val fontDirectory: Path = dataDirectory.resolve("fonts")

    val defaultOfflineLibraryPath: Path = dataDirectory.resolve("offline_libraries")

    fun containsMangaJaNaiModels(): Boolean {
        if (mangaJaNaiInstallPath.notExists()) return false
        val entries = mangaJaNaiInstallPath.listDirectoryEntries().map { it.fileName.toString() }
        return entries.containsAll(mangaJaNaiModelFiles) &&
                entries.any { mangaJaNaiIllustrationModelFiles.contains(it) }
    }

    private val cachePath: Path = DesktopFolders.temp
    val okHttpCachePath: Path = cachePath.resolve("okHttp")
    val coilCachePath: Path = cachePath.resolve("coil")
    val readerCachePath: Path = cachePath.resolve("reader")
    val readerUpscaleCachePath: Path = cachePath.resolve("reader_upscale")

    val databaseDirectory: Path = dataDirectory
}