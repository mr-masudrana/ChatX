package com.chatx.app.ui.screens.userprofile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatx.app.data.profile.Profile
import com.chatx.app.data.profile.ProfileRepository
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UserProfileUiState(
    val isLoading: Boolean = true,
    val profile: Profile? = null,
    val avatarUrl: String? = null,
    val errorMessage: String? = null
)

/** Another person's profile: picture, name, @username, bio and when they were last online. */
@HiltViewModel
class UserProfileViewModel @Inject constructor(
    private val repository: ProfileRepository,
    savedStateHandle: SavedStateHandle
) : BaseViewModel<UserProfileUiState>(UserProfileUiState()) {

    private val userId: String = checkNotNull(savedStateHandle.get<String>("userId"))

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            setState { it.copy(isLoading = true, errorMessage = null) }
            try {
                val profile = repository.getProfile(userId)
                setState { it.copy(isLoading = false, profile = profile) }
                profile.avatarUrl?.let { path ->
                    try {
                        val link = repository.avatarLink(path)
                        setState { it.copy(avatarUrl = link) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The letter placeholder stays.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not load this profile.")
                setState { it.copy(isLoading = false, errorMessage = message) }
            }
        }
    }
}
