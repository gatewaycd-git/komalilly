// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.continuous

import snd.komelia.ui.reader.image.PageMetadata

/** Which page the reader has come to, from the first and the last page on screen each time the pages moved. */
internal class PageReached(private var first: PageMetadata, private var last: PageMetadata) {

    /** Other pages are on screen, but the reader didn't scroll to them. */
    fun settle(first: PageMetadata, last: PageMetadata) {
        this.first = first
        this.last = last
    }

    /** The page come to by scrolling, or null when it is still the same one. */
    fun scrolledTo(first: PageMetadata, last: PageMetadata): PageMetadata? {
        val reached = when {
            this.first.bookId != first.bookId -> first
            // back; also when a page of the next book was on screen, which counted as going on to this one's last page
            this.first.pageNumber > first.pageNumber -> first
            // over more than one page at once: a jump
            first.pageNumber - this.first.pageNumber > 2 -> first
            // on, into the next book or in this one. The next book's page going from the screen isn't going on
            this.last.bookId != last.bookId -> last.takeIf { last.bookId != first.bookId }
            this.last.pageNumber < last.pageNumber -> last
            else -> null
        }
        if (reached != null) settle(first, last)
        // Fewer pages on screen than before: they took their real size, which is larger than the guessed one they
        // have as a book opens. Those that went are still to be read. (They counted as reached, so on a wide screen
        // the next page or two weren't saved as they were read.)
        else this.last = last
        return reached
    }
}
