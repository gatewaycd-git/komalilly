// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.media

import kotlinx.serialization.json.JsonPrimitive
import snd.komga.client.book.WPPublication

/** The book's maker laid out its pages, of one size each: picture books, some comics. */
val WPPublication.isFixedLayout: Boolean
    get() = (metadata.rendition["layout"] as? JsonPrimitive)?.content == "fixed"
