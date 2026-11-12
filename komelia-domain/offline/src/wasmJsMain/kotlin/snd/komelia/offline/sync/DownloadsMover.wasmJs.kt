// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.io.RawSource

internal actual fun PlatformFile.openForReading(): RawSource = error("No downloads in the web app")
