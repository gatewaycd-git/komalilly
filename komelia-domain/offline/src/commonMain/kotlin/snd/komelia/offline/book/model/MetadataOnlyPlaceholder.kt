package snd.komelia.offline.book.model

import io.github.vinceglb.filekit.PlatformFile

/** Placeholder file of metadata-only books; see [OfflineBook.fileDownloaded]. */
internal expect fun metadataOnlyPlaceholderFile(): PlatformFile
