package com.chatx.app.ui.screens.profile

import androidx.lifecycle.viewModelScope
import com.chatx.app.data.profile.MAX_BIO_LENGTH
import com.chatx.app.data.profile.MAX_DISPLAY_NAME_LENGTH
import com.chatx.app.data.profile.ProfileRepository
import com.chatx.app.data.profile.isValidUsername
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val username: String = "",
    val displayName: String = "",
    val bio: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: ProfileRepository
) : BaseViewModel<ProfileUiState>(ProfileUiState()) {

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            setState { it.copy(isLoading = true, errorMessage = null) }
            try {
                val profile = repository.getMyProfile()
                setState {
                    it.copy(
                        isLoading = false,
                        username = profile.username.orEmpty(),
                        displayName = profile.displayName,
                        bio = profile.bio
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not load profile.")
                setState { it.copy(isLoading = false, errorMessage = message) }
            }
        }
    }

    fun onUsernameChange(value: String) = setState { it.copy(username = value) }
    fun onDisplayNameChange(value: String) =
        setState { it.copy(displayName = value.take(MAX_DISPLAY_NAME_LENGTH)) }
    fun onBioChange(value: String) = setState { it.copy(bio = value.take(MAX_BIO_LENGTH)) }

    fun save() {
        val current = uiState.value
        val username = current.username
        val displayName = current.displayName.trim()
        val bio = current.bio.trim()

        val validationError = when {
            !isValidUsername(username) ->
                "Username must be 3-20 characters: a-z, 0-9 or underscore."
            displayName.isEmpty() -> "Please enter your display name."
            else -> null
        }
        if (validationError != null) {
            setState { it.copy(errorMessage = validationError, infoMessage = null) }
            return
        }

        viewModelScope.launch {
            setState { it.copy(isSaving = true, errorMessage = null, infoMessage = null) }
            try {
                repository.updateMyProfile(username, displayName, bio)
                setState { it.copy(isSaving = false, infoMessage = "Profile saved.") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = if (e.message?.contains("duplicate", ignoreCase = true) == true) {
                    "This username is already taken."
                } else {
                    userMessage(e, "Could not save profile.")
                }
                setState { it.copy(isSaving = false, errorMessage = message) }
            }
        }
    }
}
