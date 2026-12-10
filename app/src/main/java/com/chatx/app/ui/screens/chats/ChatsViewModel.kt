package com.chatx.app.ui.screens.chats

import androidx.lifecycle.viewModelScope
import com.chatx.app.data.profile.Profile
import com.chatx.app.data.profile.ProfileRepository
import com.chatx.app.data.profile.sanitizeUsernameInput
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

const val MIN_SEARCH_LENGTH = 3

data class ChatsUiState(
    val isLoading: Boolean = false,
    val query: String = "",
    val results: List<Profile> = emptyList(),
    val errorMessage: String? = null
)

@HiltViewModel
class ChatsViewModel @Inject constructor(
    private val repository: ProfileRepository
) : BaseViewModel<ChatsUiState>(ChatsUiState()) {

    private var searchJob: Job? = null

    fun onQueryChange(raw: String) {
        val query = sanitizeUsernameInput(raw)
        setState { it.copy(query = query, errorMessage = null) }

        searchJob?.cancel()
        if (query.length < MIN_SEARCH_LENGTH) {
            setState { it.copy(isLoading = false, results = emptyList()) }
            return
        }

        searchJob = viewModelScope.launch {
            delay(300) // wait for typing to settle before querying
            setState { it.copy(isLoading = true) }
            try {
                val results = repository.searchByUsername(query)
                setState { it.copy(isLoading = false, results = results) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState {
                    it.copy(isLoading = false, errorMessage = e.message ?: "Search failed.")
                }
            }
        }
    }
}
