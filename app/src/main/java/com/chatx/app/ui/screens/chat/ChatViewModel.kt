package com.chatx.app.ui.screens.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatx.app.data.chat.ChatRepository
import com.chatx.app.data.chat.Message
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

const val MAX_MESSAGE_LENGTH = 4000

data class ChatUiState(
    val isLoading: Boolean = true,
    val isSending: Boolean = false,
    val currentUserId: String? = null,
    val conversationId: String? = null,
    val messages: List<Message> = emptyList(),
    val draft: String = "",
    val errorMessage: String? = null
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
    savedStateHandle: SavedStateHandle
) : BaseViewModel<ChatUiState>(ChatUiState()) {

    private val otherUserId: String = checkNotNull(savedStateHandle.get<String>("userId"))

    init {
        openConversation()
    }

    private fun openConversation() {
        viewModelScope.launch {
            setState {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    currentUserId = repository.currentUserIdOrNull()
                )
            }
            try {
                val conversationId = repository.getOrCreateConversation(otherUserId)
                setState { it.copy(conversationId = conversationId) }
                loadMessages(conversationId)
                observeLive(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(isLoading = false, errorMessage = e.message ?: "Could not open chat.") }
            }
        }
    }

    private fun observeLive(conversationId: String) {
        viewModelScope.launch {
            try {
                repository.observeNewMessages(conversationId).collect { message ->
                    addMessage(message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(errorMessage = "Live updates are unavailable. Reopen the chat to refresh.") }
            }
        }
    }

    /** Adds a message only once, because both realtime and the sender's reload can deliver it. */
    private fun addMessage(message: Message) {
        setState { state ->
            if (state.messages.any { it.id == message.id }) {
                state
            } else {
                state.copy(messages = state.messages + message)
            }
        }
    }

    private suspend fun loadMessages(conversationId: String) {
        try {
            val messages = repository.loadMessages(conversationId)
            setState { it.copy(isLoading = false, messages = messages) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            setState { it.copy(isLoading = false, errorMessage = e.message ?: "Could not load messages.") }
        }
    }

    fun onDraftChange(value: String) = setState { it.copy(draft = value.take(MAX_MESSAGE_LENGTH)) }

    fun send() {
        val current = uiState.value
        val conversationId = current.conversationId ?: return
        val text = current.draft.trim()
        if (text.isEmpty() || current.isSending) return

        viewModelScope.launch {
            setState { it.copy(isSending = true, errorMessage = null) }
            try {
                repository.sendMessage(conversationId, text)
                setState { it.copy(isSending = false, draft = "") }
                // Reload as a fallback in case realtime is slow. Duplicates are avoided by id.
                loadMessages(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(isSending = false, errorMessage = e.message ?: "Message not sent.") }
            }
        }
    }
}
