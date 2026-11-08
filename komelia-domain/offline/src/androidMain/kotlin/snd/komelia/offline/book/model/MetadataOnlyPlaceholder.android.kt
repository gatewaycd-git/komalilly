package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile
import java.io.File

internal actual fun metadataOnlyPlaceholderFile(): PlatformFile = PlatformFile(File(""))
