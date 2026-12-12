package com.chatx.app.ui.screens.profile

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.chatx.app.data.media.MediaProcessor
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
    val avatarPath: String? = null,
    val avatarUrl: String? = null,
    val isUploadingAvatar: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: ProfileRepository,
    private val media: MediaProcessor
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
                        bio = profile.bio,
                        avatarPath = profile.avatarUrl
                    )
                }
                loadAvatarLink(profile.avatarUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not load profile.")
                setState { it.copy(isLoading = false, errorMessage = message) }
            }
        }
    }

    private suspend fun loadAvatarLink(path: String?) {
        if (path == null) return
        try {
            val link = repository.avatarLink(path)
            setState { if (it.avatarPath == path) it.copy(avatarUrl = link) else it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The letter placeholder stays.
        }
    }

    /** The user picked a photo: shrink it, upload it and show it. */
    fun onAvatarPicked(uri: Uri) {
        if (uiState.value.isUploadingAvatar) return
        viewModelScope.launch {
            setState { it.copy(isUploadingAvatar = true, errorMessage = null, infoMessage = null) }
            try {
                val jpeg = media.compressForUpload(uri, maxSide = 512, quality = 85)
                    ?: throw IllegalArgumentException("unreadable image")
                val path = repository.uploadMyAvatar(jpeg)
                setState { it.copy(avatarPath = path, avatarUrl = null, isUploadingAvatar = false, infoMessage = "Photo updated.") }
                loadAvatarLink(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not update the photo.")
                setState { it.copy(isUploadingAvatar = false, errorMessage = message) }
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
