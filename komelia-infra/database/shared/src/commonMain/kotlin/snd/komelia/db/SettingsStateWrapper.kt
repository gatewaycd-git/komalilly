// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SettingsStateWrapper<T>(
    settings: T,
    private val saveSettings: suspend (T) -> Unit
) {
    private val _state: MutableStateFlow<T> = MutableStateFlow(settings)
    val state = _state.asStateFlow()

    // fork: one change at a time. Each change saves the whole settings row, so two changes started together (the
    // card width slider saves its width and its count at once) both started from the same old settings and the
    // second save undid the first.
    private val changes = Mutex()

    inline fun <R> mapState(crossinline transform: suspend (value: T) -> R): Flow<R> {
        return state.map(transform).distinctUntilChanged()
    }

    suspend fun transform(transform: suspend (settings: T) -> T) {
        changes.withLock {
            val transformed = transform(_state.value)
            saveSettings(transformed)
            _state.value = transformed
        }
    }
}
