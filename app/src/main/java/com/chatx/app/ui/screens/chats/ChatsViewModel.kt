package com.chatx.app.ui.screens.chats

import androidx.lifecycle.viewModelScope
import com.chatx.app.data.chat.ChatRepository
import com.chatx.app.data.chat.ConversationSummary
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
    val isLoadingConversations: Boolean = false,
    val conversations: List<ConversationSummary> = emptyList(),
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<Profile> = emptyList(),
    val errorMessage: String? = null
)

@HiltViewModel
class ChatsViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val chatRepository: ChatRepository
) : BaseViewModel<ChatsUiState>(ChatsUiState()) {

    private var searchJob: Job? = null

    init {
        loadConversations()
    }

    fun loadConversations() {
        viewModelScope.launch {
            setState { it.copy(isLoadingConversations = true) }
            try {
                val conversations = chatRepository.listConversations()
                setState { it.copy(isLoadingConversations = false, conversations = conversations) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState {
                    it.copy(isLoadingConversations = false, errorMessage = e.message ?: "Could not load chats.")
                }
            }
        }
    }

    fun onQueryChange(raw: String) {
        val query = sanitizeUsernameInput(raw)
        setState { it.copy(query = query, errorMessage = null) }

        searchJob?.cancel()
        if (query.length < MIN_SEARCH_LENGTH) {
            setState { it.copy(isSearching = false, results = emptyList()) }
            return
        }

        searchJob = viewModelScope.launch {
            delay(300)
            setState { it.copy(isSearching = true) }
            try {
                val results = profileRepository.searchByUsername(query)
                setState { it.copy(isSearching = false, results = results) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(isSearching = false, errorMessage = e.message ?: "Search failed.") }
            }
        }
    }
}
