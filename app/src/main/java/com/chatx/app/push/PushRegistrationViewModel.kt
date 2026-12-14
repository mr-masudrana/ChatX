package com.chatx.app.push

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Registers this device for push as soon as the user reaches the main app. */
@HiltViewModel
class PushRegistrationViewModel @Inject constructor(
    private val tokens: PushTokenRepository
) : ViewModel() {
    init {
        viewModelScope.launch {
            try {
                tokens.registerCurrentToken()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Retried the next time the app opens
            }
        }
    }
}
