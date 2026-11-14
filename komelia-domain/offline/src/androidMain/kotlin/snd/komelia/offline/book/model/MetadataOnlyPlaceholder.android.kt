// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile
import java.io.File

internal actual fun metadataOnlyPlaceholderFile(): PlatformFile = PlatformFile(File(""))
