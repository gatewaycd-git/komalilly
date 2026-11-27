// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import snd.komelia.finder.FindDetails
import snd.komelia.finder.FinderSource
import snd.komelia.finder.KeyCheck

/** What the ComicVine key line under the field says. */
sealed interface KeyStatus {
    data object None : KeyStatus
    data object Checking : KeyStatus
    data class Checked(val result: KeyCheck) : KeyStatus
    data object Removed : KeyStatus
}

/** Settings › Find details: the switch, the sources and the ComicVine key. */
class FindDetailsSettingsViewModel(private val findDetails: FindDetails) : ScreenModel {
    val enabled: StateFlow<Boolean> = findDetails.enabled.stateIn(screenModelScope, SharingStarted.Eagerly, false)
    val sources: StateFlow<Set<FinderSource>> =
        findDetails.sources.stateIn(screenModelScope, SharingStarted.Eagerly, FinderSource.entries.toSet())
    val hasKey: StateFlow<Boolean> = findDetails.hasComicVineKey
    val showSensitive: StateFlow<Boolean> =
        findDetails.showSensitive.stateIn(screenModelScope, SharingStarted.Eagerly, false)

    private val _keyStatus = MutableStateFlow<KeyStatus>(KeyStatus.None)
    val keyStatus: StateFlow<KeyStatus> = _keyStatus

    fun setEnabled(on: Boolean) = screenModelScope.launch { findDetails.setEnabled(on) }

    fun setShowSensitive(on: Boolean) = screenModelScope.launch { findDetails.setShowSensitive(on) }

    fun setSource(source: FinderSource, on: Boolean) =
        screenModelScope.launch { findDetails.setSourceEnabled(source, on) }

    /** Saves the pasted key and checks it with ComicVine straight away. */
    fun saveKey(key: String) = screenModelScope.launch {
        // checking the key sends it to ComicVine: never while Find details is off
        if (key.isBlank() || !enabled.value) return@launch
        _keyStatus.value = KeyStatus.Checking
        val result = findDetails.saveComicVineKey(key)
        _keyStatus.value = result?.let { KeyStatus.Checked(it) } ?: KeyStatus.None
    }

    fun removeKey() = screenModelScope.launch {
        findDetails.removeComicVineKey()
        _keyStatus.value = KeyStatus.Removed
    }
}
