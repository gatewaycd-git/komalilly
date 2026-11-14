// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile

// the web app has no offline mode, so metadata-only books are never created there
internal actual fun metadataOnlyPlaceholderFile(): PlatformFile = error("Offline books are not supported on web")
