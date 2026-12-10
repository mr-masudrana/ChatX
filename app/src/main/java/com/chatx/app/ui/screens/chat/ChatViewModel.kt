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
    val isLive: Boolean = false,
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
                observeLive(conversationId)
                loadMessages(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(isLoading = false, errorMessage = e.message ?: "Could not open chat.") }
            }
        }
    }

    /** Realtime listener: adds new messages as soon as they are inserted. */
    private fun observeLive(conversationId: String) {
        viewModelScope.launch {
            try {
                repository.observeNewMessages(conversationId).collect { message ->
                    setState { it.copy(isLive = true) }
                    addMessage(message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState {
                    it.copy(
                        isLive = false,
                        errorMessage = "Realtime error: ${e.javaClass.simpleName}: ${e.message}"
                    )
                }
            }
        }
    }

    /** Adds a message only once, because realtime and the reload can both deliver it. */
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
            val fetched = repository.loadMessages(conversationId)
            val fetchedIds = fetched.map { it.id }.toSet()
            setState { state ->
                // Keep messages that realtime delivered while the fetch was running
                val extra = state.messages.filter { it.id !in fetchedIds }
                state.copy(isLoading = false, messages = fetched + extra)
            }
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
                // One reload after sending, so your own message appears even if realtime is slow.
                loadMessages(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState { it.copy(isSending = false, errorMessage = e.message ?: "Message not sent.") }
            }
        }
    }
}