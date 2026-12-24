// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.fonts

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.ktor.utils.io.core.String
import io.ktor.utils.io.core.append
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.core.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

private val illegalFontNameCharsRegex = "[^A-Za-z0-9 ]".toRegex()

class UserFont(
    val name: String,
    val path: Path,
) {
    /**
     * What the text reader knows it by, and keeps as the font chosen. fork (24 Dec): the same each time for a name
     * without Latin letters too: it was another random one at every start, and the chosen font was gone.
     */
    val canonicalName: String
        get() = name.replace(illegalFontNameCharsRegex, "")
            .ifBlank { "font_" + name.map { it.code.toString(16) }.joinToString("") }

    suspend fun getBytes(): ByteArray {
        return withContext(Dispatchers.Default) {
            SystemFileSystem.source(path).buffered().readByteArray()
        }
    }

//    suspend fun asComposeFont(): Font {
//        return Font(
//            identity = "Komelia_$name",
//            data = getBytes(),
//            weight = FontWeight.Normal,
//            style = FontStyle.Normal
//        )
//    }

    fun deleteFontFile() {
        if (SystemFileSystem.exists(path)) {
            SystemFileSystem.delete(path)
        }
    }

    companion object {
        suspend fun saveFontToAppDirectory(
            name: String,
            file: PlatformFile,
        ): UserFont? {
            val fontsDir = userFontsDirectory() ?: return null
            val fileSystem = SystemFileSystem
            fileSystem.createDirectories(fontsDir)
            val extension = file.name.substringAfterLast(".", "")

            val newFileName = buildString {
                append(name)
                if (extension.isNotBlank() && !name.endsWith(extension)) append(".$extension")
            }
            val newFile = Path(fontsDir, newFileName)
            val bytes = file.readBytes()
            val fileSink = fileSystem.sink(newFile).buffered()
            fileSink.writeFully(bytes)
            fileSink.flush()

            return UserFont(name, newFile)
        }
    }
}

expect fun getSystemFontNames(): List<String>

expect fun userFontsDirectory(): Path?