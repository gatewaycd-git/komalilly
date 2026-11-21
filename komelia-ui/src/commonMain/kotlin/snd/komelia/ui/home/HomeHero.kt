// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

package snd.komelia.ui.home

import snd.komelia.komga.api.model.KomeliaBook

/** The book you're reading now and the next few books of its series, for the top of Home. */
data class HomeHero(val book: KomeliaBook, val upNext: List<KomeliaBook>)
