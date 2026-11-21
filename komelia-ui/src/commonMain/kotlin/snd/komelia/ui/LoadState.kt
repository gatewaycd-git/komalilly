// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

sealed interface LoadState<out T> {
    data object Uninitialized : LoadState<Nothing>
    data object Loading : LoadState<Nothing>
    data class Error(val exception: Throwable) : LoadState<Nothing>
    data class Success<T>(val value: T) : LoadState<T>
}

