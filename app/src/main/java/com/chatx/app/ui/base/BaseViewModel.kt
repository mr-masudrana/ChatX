package com.chatx.app.ui.base

import android.util.Log
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Base ViewModel that exposes a read-only UI state and
 * allows subclasses to update it through a single function.
 */
abstract class BaseViewModel<S>(initialState: S) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<S> = _uiState.asStateFlow()

    protected fun setState(reducer: (S) -> S) {
        _uiState.update(reducer)
    }

    /**
     * Returns a user-friendly message for [error]. Only the exception type is logged:
     * server messages can contain row data, and message content must never reach logs.
     */
    protected fun userMessage(error: Throwable, fallback: String): String {
        Log.w(javaClass.simpleName, "Request failed: ${error::class.simpleName}")
        return error.toUserMessage(fallback)
    }
}
