// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile

/** Placeholder file of metadata-only books; see [OfflineBook.fileDownloaded]. */
internal expect fun metadataOnlyPlaceholderFile(): PlatformFile
