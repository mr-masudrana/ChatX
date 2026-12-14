package com.chatx.app.ui.screens.chat

import com.chatx.app.data.chat.isUndecryptable
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.chatx.app.data.chat.ChatRepository
import com.chatx.app.data.media.MediaProcessor
import com.chatx.app.data.chat.MESSAGE_PAGE_SIZE
import com.chatx.app.data.chat.Message
import com.chatx.app.data.chat.ConversationSummary
import com.chatx.app.data.chat.ReadState
import com.chatx.app.data.chat.Reaction
import com.chatx.app.data.local.LocalMessageStore
import com.chatx.app.data.local.PendingLocal
import com.chatx.app.data.profile.ProfileRepository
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
import com.chatx.app.data.crypto.E2eeSessionManager
import com.chatx.app.data.media.VoiceRecorder
import com.chatx.app.push.ActiveChat

const val MAX_MESSAGE_LENGTH = 4000

private const val HEARTBEAT_MILLIS = 60_000L
private const val PRESENCE_REFRESH_MILLIS = 30_000L

// Reaction removals cannot be pushed reliably by the server, so reactions are also re-read now and then.
private const val REACTION_REFRESH_MILLIS = 20_000L

// Reconnecting the live channel: wait 2 s, then 4 s, 8 s ... up to 30 s between attempts.
private const val RECONNECT_MIN_MILLIS = 2_000L
private const val RECONNECT_MAX_MILLIS = 30_000L
private const val LIVE_PAUSED_NOTICE = "Live updates paused. Reconnecting..."

// Photo links are valid for one hour (see ChatRepository.signedUrl); renew them 5 minutes early.
private const val SIGNED_URL_VALID_MILLIS = 60 * 60_000L
private const val SIGNED_URL_RENEW_MARGIN_MILLIS = 5 * 60_000L

// A photo that still fails to load gets a new link at most this often.
private const val IMAGE_RETRY_MIN_MILLIS = 30_000L

// Upper bound for one catch-up run (40 pages x 50 = 2000 missed messages).
private const val MAX_CATCH_UP_PAGES = 40

/** A message the user sent that the server has not confirmed yet (or that failed to send). */
data class PendingMessage(
    val localId: String,
    val body: String,
    val failed: Boolean = false,
    val replyToId: String? = null,
    val queuedAt: Long = System.currentTimeMillis()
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
    val otherMuted: Boolean = false,
    val isUploading: Boolean = false,
    val isRecording: Boolean = false,
    val imageUrls: Map<String, String> = emptyMap(),
    val hasMore: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val draft: String = "",
    val isBlocked: Boolean = false,
    val otherAvatarPath: String? = null,
    val otherAvatarUrl: String? = null,
    val infoMessage: String? = null,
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
    private val media: MediaProcessor,
    private val voice: VoiceRecorder,
    private val sessions: E2eeSessionManager,
    private val profiles: ProfileRepository,
    savedStateHandle: SavedStateHandle
) : BaseViewModel<ChatUiState>(ChatUiState()) {

    private val otherUserId: String = checkNotNull(savedStateHandle.get<String>("userId"))

    // Passed in by the chat list, so the chat opens without the network. Null when opened from search.
    private val knownConversationId: String? = savedStateHandle.get<String>("conversationId")

    // Only one sync runs at a time (open, reconnect and resume can overlap).
    private val syncLock = Mutex()
    private var initialSyncDone = false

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
                val conversationId = knownConversationId
                    ?: repository.getOrCreateConversation(otherUserId)
                setState { it.copy(conversationId = conversationId) }
                if (visible) ActiveChat.conversationId = conversationId
                refreshMuted()
                // Start the encrypted session in the background; messages do not wait for it
                viewModelScope.launch {
                    try {
                        sessions.ensureSession(otherUserId)
                        if (sessions.identityChanged(otherUserId)) {
                            sessions.acknowledgeIdentityChange(otherUserId)
                            showInfo(
                                "Your contact's security code has changed (they may have reinstalled the app). " +
                                    "Verify it with them if this is unexpected.",
                                durationMs = 10_000
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Retried the next time this chat opens
                    }
                }

                observeLocal(me, conversationId)
                // Subscribe first, then sync, so nothing sent in between is missed.
                startLiveUpdates(me, conversationId)
                startReactionUpdates(conversationId)
                startReceiptUpdates(conversationId)
                startPresence()
                loadBlockState()
                loadOtherAvatar()
                restorePending(me, conversationId)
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
                    ensureImageUrls(messages)
                    ensureSealedPhotos(messages)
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

    /**
     * Returns once the realtime channel is subscribed (or has failed), then keeps saving new
     * messages. If the channel drops, it reconnects with a growing delay and, after each
     * reconnect, catches up on everything that was missed in the meantime.
     */
    private suspend fun startLiveUpdates(me: String, conversationId: String) {
        val ready = CompletableDeferred<Unit>()
        viewModelScope.launch {
            var attempt = 0
            var backoff = RECONNECT_MIN_MILLIS
            while (true) {
                val startedAt = System.currentTimeMillis()
                try {
                    repository.observeNewMessages(conversationId) {
                        ready.complete(Unit)
                        if (attempt > 0) {
                            viewModelScope.launch { sync(me, conversationId, quiet = true) }
                        }
                    }.collect { message -> saveLocally(me, message) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("ChatViewModel", "Live channel failed: ${e::class.simpleName}")
                    setState { if (it.errorMessage == null) it.copy(errorMessage = LIVE_PAUSED_NOTICE) else it }
                }
                ready.complete(Unit)
                attempt++
                // A channel that stayed up for a while was healthy, so start the delays over.
                if (System.currentTimeMillis() - startedAt > RECONNECT_MAX_MILLIS) backoff = RECONNECT_MIN_MILLIS
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(RECONNECT_MAX_MILLIS)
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
    private suspend fun sync(me: String, conversationId: String, quiet: Boolean = false) {
        syncLock.withLock { doSync(me, conversationId, quiet) }
    }

    private suspend fun doSync(me: String, conversationId: String, quiet: Boolean) {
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
            initialSyncDone = true
            // The server was reachable, so a "reconnecting" notice is out of date.
            setState { if (it.errorMessage == LIVE_PAUSED_NOTICE) it.copy(errorMessage = null) else it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = userMessage(e, "Could not load messages.")
            if (!quiet) {
                setState {
                    it.copy(
                        errorMessage = if (it.messages.isEmpty()) message else "Showing saved messages. $message"
                    )
                }
            }
        } finally {
            setState { it.copy(isLoading = false) }
        }
    }

    /** Keeps reactions in sync: reloads them whenever a reaction is added or removed in this chat. */
    private fun startReactionUpdates(conversationId: String) {
        viewModelScope.launch {
            while (true) {
                delay(REACTION_REFRESH_MILLIS)
                if (visible) refreshReactions(conversationId)
            }
        }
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

    fun setReplyTo(message: Message?) {
        if (message?.isUndecryptable == true) return
        setState { it.copy(replyTo = message) }
    }

    /** Called by the screen when it is shown (true) or hidden (false). */
    fun setVisible(isVisible: Boolean) {
        visible = isVisible
        ActiveChat.conversationId = if (isVisible) uiState.value.conversationId else null
        updateHeartbeat(isVisible)
        if (isVisible) viewModelScope.launch { refreshPresence() }
        val conversationId = uiState.value.conversationId ?: return
        if (isVisible) ensureImageUrls(uiState.value.messages)
        if (isVisible) ensureSealedPhotos(uiState.value.messages)
        if (isVisible && initialSyncDone) {
            // Coming back to the chat: pick up anything missed while it was in the background.
            uiState.value.currentUserId?.let { me ->
                viewModelScope.launch { sync(me, conversationId, quiet = true) }
            }
        }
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
    /** Forwards a text or photo message to another chat and says so when it is done. */
    fun forward(message: Message, targetConversationId: String) {
        if (message.deletedAt != null || message.isUndecryptable ||
            (message.body.isBlank() && message.attachmentPath == null)
        ) return
        viewModelScope.launch {
            try {
                repository.forwardMessage(message, targetConversationId)
                showInfo("Forwarded")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not forward the message.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** A short confirmation that disappears by itself. */
    private fun showInfo(text: String, durationMs: Long = 3_000) {
        setState { it.copy(infoMessage = text) }
        viewModelScope.launch {
            delay(durationMs)
            setState { if (it.infoMessage == text) it.copy(infoMessage = null) else it }
        }
    }

    /** The chat partner's profile picture for the header. Without one (or offline) a letter shows. */
    private fun loadOtherAvatar() {
        viewModelScope.launch {
            try {
                val path = profiles.getProfile(otherUserId).avatarUrl ?: return@launch
                val link = profiles.avatarLink(path)
                setState { it.copy(otherAvatarPath = path, otherAvatarUrl = link) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not essential: the letter placeholder stays.
            }
        }
    }

    private fun loadBlockState() {
        viewModelScope.launch {
            try {
                val blocked = repository.isBlocked(otherUserId)
                setState { it.copy(isBlocked = blocked) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Unknown state: leave the chat usable.
            }
        }
    }

    /** Blocks or unblocks the other person. While blocked, neither of you can send messages here. */
    fun toggleBlock() {
        val block = !uiState.value.isBlocked
        viewModelScope.launch {
            try {
                if (block) repository.blockUser(otherUserId) else repository.unblockUser(otherUserId)
                setState { it.copy(isBlocked = block) }
                showInfo(if (block) "User blocked" else "User unblocked")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not update the block.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** Sends a report about the other person to the app's owner. */
    fun reportUser() {
        viewModelScope.launch {
            try {
                repository.reportUser(otherUserId, "Reported from chat")
                showInfo("Report sent")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not send the report.")
                setState { it.copy(errorMessage = error) }
            }
        }
    }

    /** Pins the message if it is not pinned, otherwise unpins it. The change is saved locally. */
    fun togglePin(message: Message) {
        if (message.isUndecryptable) return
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
                if (visible) refreshPresence()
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

    /** Compresses the picked image, uploads it, and posts it as a message. */
    fun sendImage(uri: Uri) {
        val state = uiState.value
        val conversationId = state.conversationId ?: return
        val me = state.currentUserId ?: return
        viewModelScope.launch {
            setState { it.copy(isUploading = true, errorMessage = null) }
            try {
                val bytes = media.compressForUpload(uri)
                    ?: throw IllegalStateException("Could not read this image.")
                val sent = repository.sendImage(conversationId, bytes)
                saveLocally(me, sent)
                setState { it.copy(isUploading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not send the image.")
                setState { it.copy(isUploading = false, errorMessage = error) }
            }
        }
    }

    /** Sends any allowed file the user picked: video, audio or document. */
    fun sendFile(uri: Uri) {
        val state = uiState.value
        val conversationId = state.conversationId ?: return
        val me = state.currentUserId ?: return
        viewModelScope.launch {
            setState { it.copy(isUploading = true, errorMessage = null) }
            try {
                val file = media.readFile(uri)
                val sent = repository.sendAttachment(conversationId, file.bytes, file.mime, file.name)
                saveLocally(me, sent)
                setState { it.copy(isUploading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not send the file.")
                setState { it.copy(isUploading = false, errorMessage = error) }
            }
        }
    }

    /** Starts a voice recording, or stops it and sends the result. */
    fun toggleRecording() {
        val state = uiState.value
        val conversationId = state.conversationId ?: return
        val me = state.currentUserId ?: return
        if (!state.isRecording) {
            try {
                voice.start()
                setState { it.copy(isRecording = true, errorMessage = null) }
            } catch (e: Exception) {
                setState { it.copy(errorMessage = "Could not start recording.") }
            }
            return
        }
        val bytes = voice.stop()
        setState { it.copy(isRecording = false) }
        if (bytes == null || bytes.isEmpty()) {
            setState { it.copy(errorMessage = "Nothing was recorded.") }
            return
        }
        viewModelScope.launch {
            setState { it.copy(isUploading = true) }
            try {
                val sent = repository.sendAttachment(conversationId, bytes, "audio/mp4", "voice-message.m4a")
                saveLocally(me, sent)
                setState { it.copy(isUploading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not send the voice message.")
                setState { it.copy(isUploading = false, errorMessage = error) }
            }
        }
    }

    fun reportError(message: String) = setState { it.copy(errorMessage = message) }

    override fun onCleared() {
        voice.cancel()
        super.onCleared()
    }

    /** Fetches a temporary link for each attachment that is not yet known. */
    // Link bookkeeping. Only touched from the main thread (inside viewModelScope).
    private val urlExpiresAt = mutableMapOf<String, Long>()
    private val urlRequested = mutableSetOf<String>()
    private val urlLastRetry = mutableMapOf<String, Long>()

    /** Makes sure every photo in [messages] has a link that is still valid for a while. */
    private val sealedRequested = mutableSetOf<String>()

    /** Downloads and opens photos sent end to end; the plaintext image lives in the app cache only. */
    private fun ensureSealedPhotos(messages: List<Message>) {
        val known = uiState.value.imageUrls
        messages.forEach { message ->
            val path = message.attachmentPath ?: return@forEach
            val key = message.attachmentKey ?: return@forEach
            if (known.containsKey(path) || !sealedRequested.add(path)) return@forEach
            viewModelScope.launch {
                try {
                    val bytes = repository.downloadSealedPhoto(path, key)
                    val file = media.cachePhoto(path, bytes, media.extensionFor(message.attachmentMime ?: "image/jpeg"))
                    setState { state -> state.copy(imageUrls = state.imageUrls + (path to file)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Retried the next time the chat is shown
                } finally {
                    sealedRequested.remove(path)
                }
            }
        }
    }

    private fun ensureImageUrls(messages: List<Message>) {
        val now = System.currentTimeMillis()
        messages.filter { it.attachmentKey == null }
            .mapNotNull { it.attachmentPath }
            .distinct()
            .filter { (urlExpiresAt[it] ?: 0L) - SIGNED_URL_RENEW_MARGIN_MILLIS < now }
            .forEach { signImageUrl(it) }
    }

    private fun signImageUrl(path: String) {
        if (!urlRequested.add(path)) return // already being requested
        viewModelScope.launch {
            try {
                val url = repository.signedUrl(path)
                urlExpiresAt[path] = System.currentTimeMillis() + SIGNED_URL_VALID_MILLIS
                setState { state -> state.copy(imageUrls = state.imageUrls + (path to url)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The placeholder stays. It is retried the next time messages load.
            } finally {
                urlRequested.remove(path)
            }
        }
    }

    /** Called when a photo failed to load (often an expired link): ask for a fresh one. */
    fun refreshImageUrl(path: String) {
        val now = System.currentTimeMillis()
        if (now - (urlLastRetry[path] ?: 0L) < IMAGE_RETRY_MIN_MILLIS) return
        urlLastRetry[path] = now
        urlExpiresAt.remove(path)
        signImageUrl(path)
    }

    private fun refreshMuted() {
        viewModelScope.launch {
            try {
                val muted = repository.isMuted(otherUserId)
                setState { it.copy(otherMuted = muted) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep the setting already shown
            }
        }
    }

    /** Mutes or unmutes this person's notifications. */
    fun toggleMute() {
        val target = !uiState.value.otherMuted
        viewModelScope.launch {
            try {
                repository.setMuted(otherUserId, target)
                setState { it.copy(otherMuted = target) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = userMessage(e, "Could not change the mute setting.")
                setState { it.copy(errorMessage = error) }
            }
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
        val me = uiState.value.currentUserId ?: return
        viewModelScope.launch { runCatchingStore { store.removePending(me, localId) } }
    }

    /** Messages written earlier but never confirmed (app closed, no network): send them again. */
    private suspend fun restorePending(me: String, conversationId: String) {
        val stored = try {
            store.loadPending(me, conversationId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        for (item in stored) {
            deliver(
                conversationId,
                PendingMessage(
                    localId = item.localId,
                    body = item.body,
                    replyToId = item.replyToId,
                    queuedAt = item.queuedAt
                )
            )
        }
    }

    private suspend fun runCatchingStore(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The pending copy is best-effort; sending itself does not depend on it.
        }
    }

    /** Changes the text of one of your own messages. The stored row is saved locally on success. */
    fun editMessage(messageId: String, newBody: String) {
        val body = newBody.trim()
        if (body.isEmpty()) return
        viewModelScope.launch {
            try {
                val updated = repository.editMessage(messageId, body, uiState.value.conversationId.orEmpty())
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
    fun deleteMessage(message: Message) {
        viewModelScope.launch {
            try {
                val updated = repository.deleteMessage(message.id, message.attachmentPath)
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
            val me = uiState.value.currentUserId
            if (me != null) {
                // Written to disk first, so the message is not lost if the app is closed now.
                runCatchingStore {
                    store.savePending(
                        PendingLocal(me, message.localId, conversationId, message.body, message.replyToId, message.queuedAt)
                    )
                }
            }
            try {
                val sent = sendLock.withLock {
                    // The local id is also the server id: a retry can never create a duplicate.
                    repository.sendMessage(
                        conversationId = conversationId,
                        body = message.body,
                        replyToId = message.replyToId,
                        id = message.localId
                    )
                }
                if (me != null) {
                    saveLocally(me, sent)
                    runCatchingStore { store.removePending(me, message.localId) }
                }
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
