package com.chatx.app.data.crypto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Runs once the user is signed in, so this device's public keys are on the server. */
@HiltViewModel
class DeviceKeysViewModel @Inject constructor(
    private val keys: DeviceKeyManager
) : ViewModel() {

    init {
        viewModelScope.launch {
            try {
                keys.ensurePublished()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Retried the next time the app opens. Messages still work meanwhile.
            }
        }
    }
}
