package com.chatx.app.ui.screens.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import com.chatx.app.ui.components.FadeInOnAppear
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chatx.app.data.chat.Message
import com.chatx.app.data.chat.QUICK_REACTIONS
import com.chatx.app.data.chat.Reaction
import com.chatx.app.data.chat.title
import com.chatx.app.ui.components.Avatar
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.chatx.app.data.chat.ALLOWED_FILE_TYPES
import com.chatx.app.data.crypto.E2EE_PREFIX

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    title: String,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    // Documents, video and audio: the system file picker, no storage permission needed
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.sendFile(uri)
    }

    // Voice messages need the microphone permission
    val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.toggleRecording()
        } else {
            viewModel.reportError("Microphone permission is needed for voice messages.")
        }
    }

    // Photo picker: no storage permission is needed
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.sendImage(uri)
    }

    // Dialog targets: tap opens the reaction picker, long press opens the menu
    var reactTarget by remember { mutableStateOf<Message?>(null) }
    var menuTarget by remember { mutableStateOf<Message?>(null) }
    var editTarget by remember { mutableStateOf<Message?>(null) }
    var forwardSource by remember { mutableStateOf<Message?>(null) }
    var deleteTarget by remember { mutableStateOf<Message?>(null) }
    var headerMenuOpen by remember { mutableStateOf(false) }
    var reportConfirm by remember { mutableStateOf(false) }

    // Tell the ViewModel when the chat is on screen, so incoming messages count as read.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setVisible(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Date headers and the scroll position both use the same rows
    val rows = remember(state.messages) { buildChatRows(state.messages) }
    // A message the server already confirmed is shown once, not also as "sending".
    val pendingShown = state.pending.filter { p -> state.messages.none { it.id == p.localId } }
    val lastMessageId = state.messages.lastOrNull()?.id

    // Jump to the newest message when the chat opens, when the user sent something, or when they
    // were already at the bottom. Someone reading older messages is not pulled away from them.
    var stickToBottom by remember { mutableStateOf(true) }
    var firstScrollDone by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) stickToBottom = !listState.canScrollForward
        }
    }
    val lastIsMine = state.messages.lastOrNull()?.senderId == state.currentUserId
    LaunchedEffect(lastMessageId, pendingShown.size) {
        if (state.messages.size + pendingShown.size == 0) return@LaunchedEffect
        val headerCount = if (state.hasMore) 1 else 0
        val total = headerCount + rows.size + pendingShown.size
        when {
            !firstScrollDone -> {
                listState.scrollToItem(total - 1)
                firstScrollDone = true
            }
            stickToBottom || pendingShown.isNotEmpty() || lastIsMine -> listState.animateScrollToItem(total - 1)
        }
    }

    // Replies look up their quoted message by id
    val messagesById = remember(state.messages) { state.messages.associateBy { it.id } }

    // Tap: emoji picker
    reactTarget?.let { message ->
        AlertDialog(
            onDismissRequest = { reactTarget = null },
            title = { Text("React") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QUICK_REACTIONS.forEach { emoji ->
                        TextButton(onClick = {
                            viewModel.toggleReaction(message.id, emoji)
                            reactTarget = null
                        }) { Text(emoji) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reactTarget = null }) { Text("Close") }
            }
        )
    }

    // Long press: menu
    menuTarget?.let { message ->
        val isMine = message.senderId == state.currentUserId
        AlertDialog(
            onDismissRequest = { menuTarget = null },
            title = { Text("Message") },
            text = {
                Column {
                    MenuItem("Reply", Icons.AutoMirrored.Filled.Reply) {
                        viewModel.setReplyTo(message)
                        menuTarget = null
                    }
                    MenuItem("Forward", Icons.AutoMirrored.Filled.Forward) {
                        forwardSource = message
                        viewModel.loadForwardTargets()
                        menuTarget = null
                    }
                    MenuItem(if (message.pinnedAt != null) "Unpin" else "Pin", Icons.Filled.PushPin) {
                        viewModel.togglePin(message)
                        menuTarget = null
                    }
                    MenuItem("Copy", Icons.Filled.ContentCopy) {
                        clipboard.setText(AnnotatedString(message.body))
                        menuTarget = null
                    }
                    if (isMine) {
                        MenuItem("Edit", Icons.Filled.Edit) {
                            editTarget = message
                            menuTarget = null
                        }
                        MenuItem("Delete for everyone", Icons.Filled.Delete) {
                            deleteTarget = message
                            menuTarget = null
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Delete for everyone: ask first, it cannot be undone
    deleteTarget?.let { message ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = { Text("Delete for everyone?") },
            text = { Text("This message will be removed for both of you. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteMessage(message)
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Report
    if (reportConfirm) {
        AlertDialog(
            onDismissRequest = { reportConfirm = false },
            icon = { Icon(Icons.Filled.Flag, contentDescription = null) },
            title = { Text("Report this user?") },
            text = { Text("The app's owner will be told about this chat partner. You can also block them from the menu.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.reportUser()
                    reportConfirm = false
                }) { Text("Report") }
            },
            dismissButton = {
                TextButton(onClick = { reportConfirm = false }) { Text("Cancel") }
            }
        )
    }

    // Forward: choose a chat
    forwardSource?.let { source ->
        AlertDialog(
            onDismissRequest = { forwardSource = null },
            title = { Text("Forward to") },
            text = {
                if (state.forwardTargets.isEmpty()) {
                    Text("No other chats yet. Start a chat from Search first.")
                } else {
                    Column {
                        state.forwardTargets.forEach { target ->
                            MenuItem(target.title, null) {
                                viewModel.forward(source, target.conversationId)
                                forwardSource = null
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardSource = null }) { Text("Cancel") }
            }
        )
    }

    // Edit dialog
    editTarget?.let { message ->
        var text by remember(message.id) { mutableStateOf(message.body) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit message") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(MAX_MESSAGE_LENGTH) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 6
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.editMessage(message.id, text)
                        editTarget = null
                    },
                    enabled = text.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            // Picture and name together open the person's profile
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenProfile),
                verticalAlignment = Alignment.CenterVertically
            ) {
            Avatar(
                name = title,
                imageUrl = state.otherAvatarUrl,
                cacheKey = state.otherAvatarPath,
                size = 40.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // "Online" and "last seen ..." fade into each other
                Crossfade(targetState = presenceLabel(state.otherLastSeen), label = "presence") { label ->
                    if (label != null) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (label == "Online") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            }
            Box {
                IconButton(onClick = { headerMenuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = headerMenuOpen, onDismissRequest = { headerMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (state.isBlocked) "Unblock" else "Block") },
                        leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                        onClick = {
                            headerMenuOpen = false
                            viewModel.toggleBlock()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Report") },
                        leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null) },
                        onClick = {
                            headerMenuOpen = false
                            reportConfirm = true
                        }
                    )
                }
            }
        }

        // Latest pinned message
        val pinnedNow = state.messages.lastOrNull { it.pinnedAt != null && it.deletedAt == null }
        val pinnedShown = rememberLastNonNull(pinnedNow)
        AnimatedVisibility(
            visible = pinnedNow != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            pinnedShown?.let { pinned ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pinned",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = previewText(pinned),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { viewModel.togglePin(pinned) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Unpin")
                }
            }
            }
        }

        // Messages
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                state.messages.isEmpty() && pendingShown.isEmpty() -> FadeInOnAppear(
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = "No messages yet. Say hello!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.hasMore) {
                        item(key = "load-older") {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (state.isLoadingOlder) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                } else {
                                    TextButton(onClick = viewModel::loadOlder) {
                                        Text("Load older messages")
                                    }
                                }
                            }
                        }
                    }

                    // Only the newest of your own messages shows a delivery status
                    val lastOwnId = state.messages
                        .lastOrNull { it.senderId == state.currentUserId && it.deletedAt == null }
                        ?.id

                    items(
                        rows,
                        key = { row ->
                            when (row) {
                                is ChatRow.DateHeader -> row.key
                                is ChatRow.MessageItem -> row.message.id
                            }
                        }
                    ) { row ->
                        when (row) {
                            is ChatRow.DateHeader -> Box(modifier = Modifier.animateItem()) { DateHeaderChip(row.label) }
                            is ChatRow.MessageItem -> {
                                val message = row.message
                                val isMine = message.senderId == state.currentUserId
                                val quoted = message.replyToId?.let { messagesById[it] }
                                val deleted = message.deletedAt != null
                                Box(modifier = Modifier.animateItem()) {
                                MessageBubble(
                                    message = message,
                                    isMine = isMine,
                                    quoteText = message.replyToId?.let {
                                        quoted?.let { previewText(it) } ?: "Replied message"
                                    },
                                    reactions = state.reactions[message.id].orEmpty(),
                                    currentUserId = state.currentUserId,
                                    status = if (message.id == lastOwnId) {
                                        receiptStatus(message, state.otherDeliveredUpTo, state.otherReadUpTo)
                                    } else {
                                        null
                                    },
                                    time = formatTime(message.createdAt),
                                    hasAttachment = message.attachmentPath != null,
                                    attachmentUrl = message.attachmentPath?.let { state.imageUrls[it] },
                                    attachmentMime = message.attachmentMime,
                                    attachmentName = message.attachmentName,
                                    attachmentKey = message.attachmentPath,
                                    onImageError = {
                                        message.attachmentPath?.let { viewModel.refreshImageUrl(it) }
                                    },
                                    onTap = if (deleted) null else ({ reactTarget = message }),
                                    onLongPress = if (deleted) null else ({ menuTarget = message }),
                                    onSwipeReply = if (deleted) null else ({ viewModel.setReplyTo(message) })
                                )
                                }
                            }
                        }
                    }
                    items(pendingShown, key = { it.localId }) { pending ->
                        Box(modifier = Modifier.animateItem()) {
                            PendingBubble(
                                pending = pending,
                                onRetry = { viewModel.retry(pending.localId) },
                                onDiscard = { viewModel.discard(pending.localId) }
                            )
                        }
                    }
                }
            }

            // Appears when the user has scrolled up, and takes them back to the newest message
            val canJumpDown by remember { derivedStateOf { listState.canScrollForward } }
            JumpToLatestButton(
                visible = canJumpDown && !state.isLoading,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                onClick = {
                    scope.launch {
                        val header = if (state.hasMore) 1 else 0
                        listState.animateScrollToItem(header + rows.size + pendingShown.size - 1)
                    }
                }
            )
        }

        AnimatedBanner(state.errorMessage, MaterialTheme.colorScheme.error, Icons.Filled.ErrorOutline)
        AnimatedBanner(state.infoMessage, MaterialTheme.colorScheme.primary, Icons.Filled.Info)

        // Reply preview
        val replyShown = rememberLastNonNull(state.replyTo)
        AnimatedVisibility(
            visible = state.replyTo != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            replyShown?.let { target ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Replying to",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = previewText(target),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { viewModel.setReplyTo(null) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel reply")
                }
            }
            }
        }

        AnimatedVisibility(
            visible = state.isRecording,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            RecordingBanner()
        }

        // Input
        if (state.isBlocked) Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "You blocked this user. Unblock them from the menu to send messages.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.draft,
                onValueChange = viewModel::onDraftChange,
                placeholder = { Text("Message") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                maxLines = 4
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = { pickFile.launch(ALLOWED_FILE_TYPES.toTypedArray()) },
                enabled = !state.isUploading && state.conversationId != null
            ) {
                Icon(Icons.Filled.AttachFile, contentDescription = "Send file")
            }
            IconButton(
                onClick = {
                    pickImage.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !state.isUploading && state.conversationId != null
            ) {
                Icon(Icons.Filled.Image, contentDescription = "Send image")
            }
            // With text in the box the button sends; otherwise it records a voice message.
            AnimatedContent(
                targetState = state.draft.isNotBlank() && !state.isRecording,
                transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                label = "send-or-record"
            ) { showSend ->
                if (showSend) {
                    IconButton(
                        onClick = viewModel::send,
                        enabled = state.conversationId != null
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                    }
                } else {
                    IconButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted || state.isRecording) {
                                viewModel.toggleRecording()
                            } else {
                                requestMic.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        enabled = !state.isUploading && state.conversationId != null
                    ) {
                        Icon(
                            imageVector = if (state.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                            tint = if (state.isRecording) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            contentDescription = if (state.isRecording) "Stop recording" else "Record voice message"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector?, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(label, modifier = Modifier.weight(1f))
    }
}

/** The round "jump to newest message" button. A separate function so that it animates on its own. */
@Composable
private fun JumpToLatestButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut()
    ) {
        SmallFloatingActionButton(onClick = onClick) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Jump to latest message")
        }
    }
}

/**
 * Keeps the last real value while an exit animation plays. Without it, a banner that fades out
 * would go blank before it has disappeared.
 */
@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    var last by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(value) { if (value != null) last = value }
    return value ?: last
}

/** A one-line notice (error or info) that slides open and closed instead of popping in. */
@Composable
private fun AnimatedBanner(text: String?, color: Color, icon: ImageVector) {
    val shown = rememberLastNonNull(text)
    AnimatedVisibility(
        visible = text != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = shown.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

/** A red dot that fades in and out while a voice message is being recorded. */
@Composable
private fun RecordingBanner() {
    val pulse by rememberInfiniteTransition(label = "recording").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "recording-dot"
    )
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .alpha(pulse)
                .background(MaterialTheme.colorScheme.error, CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Recording… tap the stop button to send",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error
        )
    }
}

/** A short text for a message, used in reply previews. */
private fun previewText(message: Message): String = when {
    message.deletedAt != null -> "This message was deleted"
    message.body.isBlank() && message.attachmentPath != null -> "Photo"
    else -> displayBody(message).take(80)
}

/**
 * "Read" if the other person has read up to this message, "Delivered" if their device has
 * saved it, otherwise "Sent". Timestamps are compared as moments in time, not as text.
 */
private fun receiptStatus(message: Message, deliveredUpTo: String?, readUpTo: String?): String = when {
    isAtOrBefore(message.createdAt, readUpTo) -> "Read"
    isAtOrBefore(message.createdAt, deliveredUpTo) -> "Delivered"
    else -> "Sent"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    isMine: Boolean,
    quoteText: String?,
    reactions: List<Reaction>,
    currentUserId: String?,
    status: String?,
    time: String?,
    hasAttachment: Boolean,
    attachmentUrl: String?,
    attachmentKey: String?,
    attachmentMime: String?,
    attachmentName: String?,
    onImageError: () -> Unit,
    onTap: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
    onSwipeReply: (() -> Unit)?
) {
    val deleted = message.deletedAt != null
    SwipeToReply(enabled = onSwipeReply != null, onReply = { onSwipeReply?.invoke() }) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Column(horizontalAlignment = if (isMine) Alignment.End else Alignment.Start) {
            Box(
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .background(
                        color = when {
                            deleted -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            isMine -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
                    .then(
                        if (onTap != null && onLongPress != null) {
                            Modifier.combinedClickable(onClick = onTap, onLongClick = onLongPress)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column {
                    if (hasAttachment && !deleted) {
                        AttachmentView(
                            url = attachmentUrl,
                            mime = attachmentMime,
                            name = attachmentName,
                            cacheKey = attachmentKey,
                            onImageError = onImageError
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                    }
                    if (message.isForwarded && !deleted) {
                        val labelColor = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                        else MaterialTheme.colorScheme.onSurfaceVariant
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.AutoMirrored.Filled.Forward,
                                contentDescription = null,
                                tint = labelColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Forwarded",
                                style = MaterialTheme.typography.labelSmall,
                                fontStyle = FontStyle.Italic,
                                color = labelColor
                            )
                        }
                    }
                    if (quoteText != null && !deleted) {
                        Text(
                            text = quoteText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isMine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.25f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                    }
                    if (deleted) {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (message.body.isNotEmpty()) {
                        Text(
                            text = displayBody(message),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isMine) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !deleted && reactions.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    reactions.groupBy { it.emoji }.forEach { (emoji, list) ->
                        val mine = list.any { it.userId == currentUserId }
                        Text(
                            text = "$emoji ${list.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .background(
                                    color = if (mine) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (time != null) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!deleted && message.editedAt != null) {
                    Text(
                        text = "edited",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!deleted && message.pinnedAt != null) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (status != null) {
                    // One tick = sent, two ticks = delivered, blue ticks = read. They fade into each other.
                    Crossfade(targetState = status, label = "receipt") { current ->
                        Icon(
                            imageVector = if (current == "Sent") Icons.Filled.Done else Icons.Filled.DoneAll,
                            contentDescription = current,
                            tint = if (current == "Read") MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
    }
}

/** A message that is still being sent, or that failed and can be retried or deleted. */
@Composable
private fun PendingBubble(
    pending: PendingMessage,
    onRetry: () -> Unit,
    onDiscard: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .alpha(animateFloatAsState(if (pending.failed) 1f else 0.6f, label = "pending-alpha").value)
                .background(
                    color = if (pending.failed) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = pending.body,
                style = MaterialTheme.typography.bodyLarge,
                color = if (pending.failed) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onPrimary
            )
        }
        if (pending.failed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Not sent",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onRetry) { Text("Retry") }
                TextButton(onClick = onDiscard) { Text("Delete") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Sending…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


@Composable
private fun ImageAttachment(url: String?, cacheKey: String?, onError: () -> Unit) {
    Box(
        modifier = Modifier
            .size(220.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        if (url == null) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        } else {
            val context = LocalContext.current
            // The link changes every hour, the photo does not: cache it under the file path so it
            // is downloaded once. A failed load (expired link) asks for a fresh link.
            val request = remember(url, cacheKey) {
                ImageRequest.Builder(context)
                    .data(url)
                    .crossfade(300)
                    .apply {
                        if (cacheKey != null) {
                            memoryCacheKey(cacheKey)
                            diskCacheKey(cacheKey)
                        }
                    }
                    .build()
            }
            AsyncImage(
                model = request,
                onError = { onError() },
                contentDescription = "Image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(220.dp)
            )
        }
    }
}


/** Chooses how an attachment is shown, based on its type. */
@Composable
private fun AttachmentView(
    url: String?,
    mime: String?,
    name: String?,
    cacheKey: String?,
    onImageError: () -> Unit
) {
    val type = mime.orEmpty()
    when {
        type.isEmpty() || type.startsWith("image/") ->
            ImageAttachment(url = url, cacheKey = cacheKey, onError = onImageError)
        type.startsWith("audio/") ->
            AudioAttachment(url = url, label = if (name == "voice-message.m4a") "Voice message" else (name ?: "Audio"))
        type.startsWith("video/") ->
            OpenCard(Icons.Filled.Videocam, name ?: "Video", "Tap to play", url, type)
        else ->
            OpenCard(Icons.Filled.InsertDriveFile, name ?: "File", "Tap to open", url, type)
    }
}

/** A card that opens a file in another app (video player, PDF viewer, Word, etc.). */
@Composable
private fun OpenCard(icon: ImageVector, title: String, subtitle: String, url: String?, mime: String) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = url != null) {
                url?.let { openUrl(context, it, mime) }
            }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun openUrl(context: Context, url: String, mime: String) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(url), mime)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No app on this phone can open this type
    }
}

/** Play and pause for voice messages and audio files. Streams from the signed link. */
@Composable
private fun AudioAttachment(url: String?, label: String) {
    if (url == null) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
        return
    }
    val player = remember(url) { MediaPlayer() }
    var ready by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(false) }

    DisposableEffect(player) {
        player.setOnPreparedListener { ready = true }
        player.setOnCompletionListener { playing = false }
        try {
            player.setDataSource(url)
            player.prepareAsync()
        } catch (e: Exception) {
            // The button stays disabled if the audio cannot be opened
        }
        onDispose { player.release() }
    }

    Row(
        modifier = Modifier
            .widthIn(max = 240.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            enabled = ready,
            onClick = {
                if (playing) {
                    player.pause()
                    playing = false
                } else {
                    player.start()
                    playing = true
                }
            }
        ) {
            Crossfade(targetState = playing, label = "play-pause") { isPlaying ->
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play"
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The text to show: a lock for messages that could not be decrypted on this device. */
private fun displayBody(message: Message): String =
    if (message.body.startsWith(E2EE_PREFIX)) "🔒 Can't decrypt this message" else message.body
