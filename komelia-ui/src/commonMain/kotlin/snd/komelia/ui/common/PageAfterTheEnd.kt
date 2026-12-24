// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

import snd.komga.client.common.Page

/**
 * The page to show in place of page [asked] (from 1), when that is past the end: its last book or series was deleted,
 * and an empty page was shown, with others before it. Null: the page asked for is the one to show.
 */
fun Page<*>.lastPageInstead(asked: Int): Int? = totalPages.coerceAtLeast(1).takeIf { content.isEmpty() && asked > it }
