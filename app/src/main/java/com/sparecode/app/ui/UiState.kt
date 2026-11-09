package com.sparecode.app.ui

/** What a screen shows for data that loads from the network. */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Data<T>(val value: T) : UiState<T>
    data object NotFound : UiState<Nothing>
    data class Error(val message: String, val retry: () -> Unit) : UiState<Nothing>
}
