package com.cse489.landmarks.ui

import com.cse489.landmarks.data.remote.ApiError
import com.cse489.landmarks.data.remote.userMessage
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface UiEvent {
    /** Success / info feedback shown as a Snackbar, optionally with an action (e.g. Undo). */
    data class Snack(val message: String, val actionLabel: String? = null, val onAction: (() -> Unit)? = null) : UiEvent

    /** Errors shown as an AlertDialog, optionally with Retry. */
    data class Dialog(val title: String, val message: String, val onRetry: (() -> Unit)? = null) : UiEvent
}

/** App-wide channel from ViewModels to the scaffold, so every screen reports success/errors the same way. */
class UiMessenger {
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    fun snack(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        _events.tryEmit(UiEvent.Snack(message, actionLabel, onAction))
    }

    fun dialog(title: String, message: String, onRetry: (() -> Unit)? = null) {
        _events.tryEmit(UiEvent.Dialog(title, message, onRetry))
    }

    /** Maps any [ApiError] to the right dialog. 403 gets its own specific message. */
    fun error(error: ApiError, retry: (() -> Unit)? = null) {
        when (error) {
            ApiError.InvalidKey -> dialog(
                "Invalid or expired API key",
                "The server rejected the API key. Check API_KEY in local.properties and rebuild the app.",
            )
            is ApiError.Network -> dialog("No connection", error.userMessage(), retry)
            else -> dialog("Something went wrong", error.userMessage(), retry)
        }
    }
}
