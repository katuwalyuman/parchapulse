package com.example.core

/** A sentence for the person using the app, worded when shown so it follows the chosen language. */
typealias UserMessage = (AppStrings) -> String

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: UserMessage) : UiState<Nothing>
}

val <T> UiState<List<T>>.items: List<T>
    get() = (this as? UiState.Success)?.data.orEmpty()
