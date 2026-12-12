package com.chatx.app.ui.screens.settings

import androidx.lifecycle.viewModelScope
import com.chatx.app.data.profile.ProfileRepository
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PrivacyUiState(
    val showLastSeen: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class PrivacyViewModel @Inject constructor(
    private val profileRepository: ProfileRepository
) : BaseViewModel<PrivacyUiState>(PrivacyUiState()) {

    init {
        viewModelScope.launch {
            try {
                val profile = profileRepository.getMyProfile()
                setState { it.copy(showLastSeen = profile.showLastSeen) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the default; the switch still works.
            }
        }
    }

    fun setShowLastSeen(show: Boolean) {
        val previous = uiState.value.showLastSeen
        setState { it.copy(showLastSeen = show, isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                profileRepository.setShowLastSeen(show)
                setState { it.copy(isSaving = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not save this setting.")
                setState { it.copy(showLastSeen = previous, isSaving = false, errorMessage = message) }
            }
        }
    }
}
