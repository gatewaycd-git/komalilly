// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.home.edit

import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import snd.komelia.homefilters.HomeScreenFilter

sealed interface FilterEditState {
    val label: MutableStateFlow<String>

    /** fork: a new row being given its name; saving waits for it, or the row was saved without one */
    val naming: Job?

    /** fork: turned off in Home's Customize sheet; stays so */
    val hidden: Boolean
    fun toFilter(order: Int): HomeScreenFilter
}