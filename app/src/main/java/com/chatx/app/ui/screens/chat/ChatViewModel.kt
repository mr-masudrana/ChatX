package com.chatx.app.ui.screens.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chatx.app.data.chat.ChatRepository
import com.chatx.app.data.chat.MESSAGE_PAGE_SIZE
import com.chatx.app.data.chat.Message
import com.chatx.app.data.chat.ConversationSummary
import com.chatx.app.data.chat.ReadState
import com.chatx.app.data.chat.Reaction
import com.chatx.app.data.local.LocalMessageStore
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject

const val MAX_MESSAGE_LENGTH = 4000

private const val HEARTBEAT_MILLIS = 60_000L
private const val PRESENCE_REFRESH_MILLIS = 30_000L

// Upper bound for one catch-up run (40 pages x 50 = 2000 missed messages).
private const val MAX_CATCH_UP_PAGES = 40

/** A message the user sent that the server has not confirmed yet (or that failed to send). */
data class PendingMessage(
    val localId: String,
    val body: String,
    val failed: Boolean = false,
    val replyToId: String? = null
)

data class ChatUiState(
    val isLoading: Boolean = true,
    val currentUserId: String? = null,
    val conversationId: String? = null,
    val messages: List<Message> = emptyList(),
    val pending: List<PendingMessage> = emptyList(),
    val replyTo: Message? = null,
    val reactions: Map<String, List<Reaction>> = emptyMap(),
    val otherDeliveredUpTo: String? = null,
    val otherReadUpTo: String? = null,
    val forwardTargets: List<ConversationSummary> = emptyList(),
    val otherLastSeen: String? = null,
    val hasMore: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val draft: String = "",
    val errorMessage: String? = null
)

/**
 * The messages on screen always come from the on-device database. The network only
 * feeds that database (history sync and realtime), so the chat opens instantly with saved
 * messages and the UI has a single source of truth.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val repository: ChatRepository,
    private val store: LocalMessageStore,
    savedStateHandle: SavedStateHandle
) : BaseViewModel<ChatUiState>(ChatUiState()) {

    private val otherUserId: String = checkNotNull(savedStateHandle.get<String>("userId"))

    // Messages are sent one at a time, in the order the user typed them.
    private val sendLock = Mutex()

    // Receipt bookkeeping. Only touched from the main thread (inside viewModelScope).
    private var visible = false
    private var newestIncoming: String? = null
    private var lastDelivered: String? = null
    private var lastRead: String? = null

    // How many of the newest local messages are shown.
    private val window = MutableStateFlow(MESSAGE_PAGE_SIZE)

    // True while the server may still hold messages older than what this device has.
    private val serverHasMore = MutableStateFlow(false)

    init {
        openConversation()
    }

    private fun openConversation() {
        viewModelScope.launch {
            val me = repository.currentUserIdOrNull()
            setState { it.copy(isLoading = true, errorMessage = null, currentUserId = me) }
            try {
                if (me == null) throw IllegalStateException("Not signed in")
                val conversationId = repository.getOrCreateConversation(otherUserId)
                setState { it.copy(conversationId = conversationId) }

                observeLocal(me, conversationId)
                // Subscribe first, then sync, so nothing sent in between is missed.
                startLiveUpdates(me, conversationId)
                startReactionUpdates(conversationId)
                startReceiptUpdates(conversationId)
                startPresence()
                sync(me, conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not open chat.")
                setState { it.copy(isLoading = false, errorMessage = message) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeLocal(me: String, conversationId: String) {
        viewModelScope.launch {
            try {
                val local = window.flatMapLatest { limit ->
                    combine(
                        store.observeLatest(me, conversationId, limit),
                        store.observeCount(me, conversationId)
                    ) { messages, count -> messages to count }
                }
                combine(local, serverHasMore) { (messages, count), more ->
                    messages to (count > messages.size || more)
                }.collect { (messages, hasMore) ->
                    acknowledgeIfNeeded(me, conversationId, messages)
                    setState {
                        it.copy(
                            messages = messages,
                            hasMore = hasMore,
                            // Show saved messages immediately; with nothing saved, wait for the sync.
                            isLoading = if (messages.isNotEmpty()) false else it.isLoading
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not read saved messages.")
                setState { it.copy(isLoading = false, errorMessage = message) }
            }
        }
    }

    /** Returns once the realtime channel is subscribed (or has failed), then keeps saving new messages. */
    private suspend fun startLiveUpdates(me: String, conversationId: String) {
        val ready = CompletableDeferred<Unit>()
        viewModelScope.launch {
            try {
                repository.observeNewMessages(conversationId) { ready.complete(Unit) }
                    .collect { message -> saveLocally(me, message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState {
                    it.copy(errorMessage = "Live updates unavailable: ${e.javaClass.simpleName}: ${e.message}")
                }
            } finally {
                ready.complete(Unit)
            }
        }
        ready.await()
    }

    private suspend fun saveLocally(me: String, message: Message) {
        try {
            store.save(me, message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = userMessage(e, "Could not save the message on this device.")
            setState { it.copy(errorMessage = error) }
        }
    }

    /**
     * Brings the device up to date. First time: the newest page. Afterwards: everything newer than
     * the last sync point, page by page, so the stored history never has a hole in the middle.
     */
    private suspend fun sync(me: String, conversationId: String) {
        try {
            val syncedUpTo = store.syncedUpTo(me, conversationId)
            if (syncedUpTo == null) {
                val latest = repository.loadLatestMessages(conversationId)
                store.saveAll(me, latest)
                latest.lastOrNull()?.let { store.markSynced(me, conversationId, it.createdAt) }
                serverHasMore.value = latest.size >= MESSAGE_PAGE_SIZE
            } else {
                var cursor: String = syncedUpTo
                var pages = 0
                while (pages < MAX_CATCH_UP_PAGES) {
                    val page = repository.loadNewerMessages(conversationId, cursor)
                    if (page.isEmpty()) break
                    store.saveAll(me, page)
                    cursor = page.last().createdAt
                    store.markSynced(me, conversationId, cursor)
                    pages++
                    if (page.size < MESSAGE_PAGE_SIZE) break
                }
                // Unknown whether older messages exist on the server; "Load older" settles it.
                serverHasMore.value = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = userMessage(e, "Could not load messages.")
            setState {
                it.copy(
                    errorMessage = if (it.messages.isEmpty()) message else "Showing saved messages. $message"
                )
            }
        } finally {
            setState { it.copy(isLoading = false) }
        }
    }

    /** Keeps reactions in sync: reloads them whenever a reaction is added or removed in this chat. */
    private fun startReactionUpdates(conversationId: String) {
        viewModelScope.launch {
            try {
                refreshReactions(conversationId)
                repository.observeReactionActivity(conversationId).collect {
                    refreshReactions(conversationId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Reactions are optional. Messages keep working without live reaction updates.
            }
        }
    }

    private suspend fun refreshReactions(conversationId: String) {
        try {
            val list = repository.loadReactions(conversationId)
            setState { it.copy(reactions = list.groupBy { reaction -> reaction.messageId }) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the reactions already on screen.
        }
    }

    /** Adds the emoji if you have not used it on this message yet, otherwise removes it. */
    fun toggleReaction(messageId: String, emoji: String) {
        val state = uiState.value
        val conversationId = state.conversationId ?: return
        val me = state.currentUserId ?: return
        val alreadyReacted = state.reactions[messageId].orEmpty()
            .any { it.userId == me && it.emoji == emoji }

        viewModelScope.launch {
            try {
                if (alreadyReacted) {
                    repository.removeReaction(messageId, emoji)
                } else {
                    repository.addReaction(conversationId, messageId, emoji)
                }
                refreshReactions(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not update the reaction.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    fun setReplyTo(message: Message?) = setState { it.copy(replyTo = message) }

    /** Called by the screen when it is shown (true) or hidden (false). */
    fun setVisible(isVisible: Boolean) {
        visible = isVisible
        updateHeartbeat(isVisible)
        if (isVisible) viewModelScope.launch { refreshPresence() }
        val conversationId = uiState.value.conversationId ?: return
        val incoming = newestIncoming ?: return
        if (isVisible && incoming != lastRead) {
            lastRead = incoming
            markRead(conversationId, incoming)
        }
    }

    /**
     * Runs after messages are saved on this device. Records delivery up to the newest message
     * from the other person, and records read as well while the chat is on screen.
     */
    private fun acknowledgeIfNeeded(me: String, conversationId: String, messages: List<Message>) {
        val incoming = messages.lastOrNull { it.senderId != me }?.createdAt ?: return
        newestIncoming = incoming
        if (incoming != lastDelivered) {
            lastDelivered = incoming
            markDelivered(conversationId, incoming)
        }
        if (visible && incoming != lastRead) {
            lastRead = incoming
            markRead(conversationId, incoming)
        }
    }

    private fun markDelivered(conversationId: String, upTo: String) {
        viewModelScope.launch {
            try {
                repository.markDelivered(conversationId, upTo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastDelivered = null // try again on the next save
            }
        }
    }

    private fun markRead(conversationId: String, upTo: String) {
        viewModelScope.launch {
            try {
                repository.markRead(conversationId, upTo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastRead = null // try again when the chat is shown next
            }
        }
    }

    /** Keeps the other person's delivered and read cursors current, for the status labels. */
    private fun startReceiptUpdates(conversationId: String) {
        viewModelScope.launch {
            try {
                refreshReadStates(conversationId)
                repository.observeReadStates(conversationId).collect {
                    refreshReadStates(conversationId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Status labels are optional. Messages keep working without them.
            }
        }
    }

    private suspend fun refreshReadStates(conversationId: String) {
        try {
            val me = uiState.value.currentUserId
            val other: ReadState? = repository.loadReadStates(conversationId)
                .firstOrNull { it.userId != me }
            setState {
                it.copy(
                    otherDeliveredUpTo = other?.deliveredUpTo,
                    otherReadUpTo = other?.readUpTo
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the labels already on screen.
        }
    }

    /** Loads the chats a message can be forwarded to. */
    fun loadForwardTargets() {
        viewModelScope.launch {
            try {
                val targets = repository.listConversations()
                setState { it.copy(forwardTargets = targets) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not load chats.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** Sends a copy of the message to another chat, marked as forwarded. */
    fun forward(message: Message, targetConversationId: String) {
        if (message.deletedAt != null || message.body.isBlank()) return
        viewModelScope.launch {
            try {
                repository.sendMessage(
                    conversationId = targetConversationId,
                    body = message.body,
                    isForwarded = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not forward the message.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** Pins the message if it is not pinned, otherwise unpins it. The change is saved locally. */
    fun togglePin(message: Message) {
        val me = uiState.value.currentUserId ?: return
        val pin = message.pinnedAt == null
        viewModelScope.launch {
            try {
                val updated = repository.setPinned(message.id, pin)
                saveLocally(me, updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not change the pin.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    private var heartbeat: Job? = null

    /** While the chat is on screen, tells the server every minute that this user is active. */
    private fun updateHeartbeat(isVisible: Boolean) {
        if (isVisible) {
            if (heartbeat == null) {
                heartbeat = viewModelScope.launch {
                    while (true) {
                        try {
                            repository.touchLastSeen()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Presence is optional. Try again on the next beat.
                        }
                        delay(HEARTBEAT_MILLIS)
                    }
                }
            }
        } else {
            heartbeat?.cancel()
            heartbeat = null
        }
    }

    /** Refreshes the other person's online status and last seen time. */
    private fun startPresence() {
        viewModelScope.launch {
            while (true) {
                refreshPresence()
                delay(PRESENCE_REFRESH_MILLIS)
            }
        }
    }

    private suspend fun refreshPresence() {
        try {
            val lastSeen = repository.loadLastSeen(otherUserId)
            setState { it.copy(otherLastSeen = lastSeen) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep the status already shown.
        }
    }

    fun loadOlder() {
        val state = uiState.value
        val conversationId = state.conversationId ?: return
        val me = state.currentUserId ?: return
        if (!state.hasMore || state.isLoadingOlder) return

        viewModelScope.launch {
            setState { it.copy(isLoadingOlder = true) }
            try {
                if (store.count(me, conversationId) <= window.value) {
                    // Everything stored is already shown, so fetch an older page from the server.
                    val oldest = store.oldestCreatedAt(me, conversationId)
                    if (oldest != null) {
                        val older = repository.loadOlderMessages(conversationId, oldest)
                        store.saveAll(me, older)
                        serverHasMore.value = older.size >= MESSAGE_PAGE_SIZE
                    } else {
                        serverHasMore.value = false
                    }
                }
                window.value += MESSAGE_PAGE_SIZE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = userMessage(e, "Could not load older messages.")
                setState { it.copy(errorMessage = message) }
            } finally {
                setState { it.copy(isLoadingOlder = false) }
            }
        }
    }

    fun onDraftChange(value: String) = setState { it.copy(draft = value.take(MAX_MESSAGE_LENGTH)) }

    /** Shows the message right away as "sending" and delivers it in the background. */
    fun send() {
        val current = uiState.value
        val conversationId = current.conversationId ?: return
        val text = current.draft.trim()
        if (text.isEmpty()) return

        val replyTo = current.replyTo?.id
        setState { it.copy(draft = "", replyTo = null) }
        deliver(
            conversationId,
            PendingMessage(localId = UUID.randomUUID().toString(), body = text, replyToId = replyTo)
        )
    }

    fun retry(localId: String) {
        val conversationId = uiState.value.conversationId ?: return
        val pending = uiState.value.pending.firstOrNull { it.localId == localId } ?: return
        deliver(conversationId, pending)
    }

    fun discard(localId: String) {
        setState { state -> state.copy(pending = state.pending.filterNot { it.localId == localId }) }
    }

    /** Changes the text of one of your own messages. The stored row is saved locally on success. */
    fun editMessage(messageId: String, newBody: String) {
        val body = newBody.trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            try {
                val updated = repository.editMessage(messageId, body)
                uiState.value.currentUserId?.let { saveLocally(it, updated) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not edit the message.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** Deletes one of your own messages for everyone. The cleared row is saved locally on success. */
    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            try {
                val updated = repository.deleteMessage(messageId)
                uiState.value.currentUserId?.let { saveLocally(it, updated) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not delete the message.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    private fun deliver(conversationId: String, message: PendingMessage) {
        setState { state ->
            state.copy(
                errorMessage = null,
                pending = state.pending.filterNot { it.localId == message.localId } +
                    message.copy(failed = false)
            )
        }
        viewModelScope.launch {
            try {
                val sent = sendLock.withLock {
                    repository.sendMessage(conversationId, message.body, message.replyToId)
                }
                uiState.value.currentUserId?.let { saveLocally(it, sent) }
                setState { state ->
                    state.copy(pending = state.pending.filterNot { it.localId == message.localId })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Message not sent.")
                setState { state ->
                    state.copy(
                        errorMessage = error,
                        pending = state.pending.map {
                            if (it.localId == message.localId) it.copy(failed = true) else it
                        }
                    )
                }
            }
        }
    }
}
