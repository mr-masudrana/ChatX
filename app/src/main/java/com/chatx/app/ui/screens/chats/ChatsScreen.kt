package com.chatx.app.ui.screens.chats

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import com.chatx.app.ui.components.NoticeBanner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.chatx.app.ui.components.Avatar
import com.chatx.app.ui.components.FadeInOnAppear
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chatx.app.data.chat.ConversationSummary
import com.chatx.app.ui.screens.chat.chatListTime
import com.chatx.app.data.chat.title
import com.chatx.app.data.profile.Profile
import com.chatx.app.ui.components.AuthTextField

@Composable
fun ChatsScreen(
    modifier: Modifier = Modifier,
    onOpenChat: (userId: String, name: String, conversationId: String?) -> Unit = { _, _, _ -> },
    viewModel: ChatsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    // Reload the chat list when returning from a chat screen
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.loadConversations()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 8.dp)
    ) {
        Text(
            text = "Chats",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        SearchPill(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))

        NoticeBanner(
            text = state.errorMessage,
            icon = Icons.Filled.ErrorOutline,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        when {
            state.query.length >= MIN_SEARCH_LENGTH -> SearchSection(
                isSearching = state.isSearching,
                query = state.query,
                results = state.results,
                onOpenChat = onOpenChat
            )

            state.isLoadingConversations && state.conversations.isEmpty() -> CenteredPanel {
                CircularProgressIndicator()
            }

            state.conversations.isEmpty() -> CenteredPanel {
                FadeInOnAppear {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.ChatBubbleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No chats yet.\nSearch a username above to start a conversation.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)
            ) {
                items(state.conversations, key = { it.conversationId }) { conversation ->
                    PersonRow(
                        modifier = Modifier.animateItem(),
                        title = conversation.title,
                        subtitle = previewLine(conversation),
                        subtitleIcon = previewIcon(conversation),
                        time = chatListTime(conversation.lastAt),
                        unread = conversation.unreadCount,
                        onClick = { onOpenChat(conversation.otherUserId, conversation.title, conversation.conversationId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchSection(
    isSearching: Boolean,
    query: String,
    results: List<Profile>,
    onOpenChat: (userId: String, name: String, conversationId: String?) -> Unit
) {
    when {
        isSearching -> CenteredPanel { CircularProgressIndicator() }

        results.isEmpty() -> CenteredPanel {
            FadeInOnAppear {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No users found for \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)
            ) {
            items(results, key = { it.id }) { profile ->
                val title = profile.displayName.ifBlank { "@${profile.username.orEmpty()}" }
                PersonRow(
                    modifier = Modifier.animateItem(),
                    title = title,
                    subtitle = "@${profile.username.orEmpty()}",
                    onClick = { onOpenChat(profile.id, title, null) }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.CenteredPanel(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** A rounded search field without a border, in the style of modern messengers. */
@Composable
private fun SearchPill(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Search by username") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            AnimatedVisibility(
                visible = value.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut()
            ) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear")
                }
            }
        },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent
        )
    )
}

/** What the second line of a chat shows: the last message, or a note for photos and deleted messages. */
private fun previewLine(c: ConversationSummary): String = when {
    c.lastDeleted -> "This message was deleted"
    c.lastHasAttachment && c.lastBody.isNullOrBlank() -> "Photo"
    c.lastHasAttachment -> "Photo: ${c.lastBody.orEmpty().take(50)}"
    !c.lastBody.isNullOrEmpty() -> c.lastBody.take(60)
    else -> "@${c.otherUsername.orEmpty()}"
}

/** A small icon in front of the preview for photos and deleted messages. */
private fun previewIcon(c: ConversationSummary): ImageVector? = when {
    c.lastDeleted -> Icons.Filled.Block
    c.lastHasAttachment -> Icons.Filled.Image
    else -> null
}

@Composable
private fun PersonRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleIcon: ImageVector? = null,
    time: String? = null,
    unread: Int = 0
) {
    Column(modifier = modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Avatar(name = title, imageUrl = null, cacheKey = null, size = 52.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (unread > 0) FontWeight.Bold else null,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (subtitleIcon != null) {
                    Icon(
                        subtitleIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (time != null || unread > 0) {
            Column(horizontalAlignment = Alignment.End) {
                if (time != null) {
                    Text(
                        text = time,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (unread > 0) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Keep the last count while the badge shrinks away, so it does not flash "0"
                var lastUnread by remember { mutableIntStateOf(unread) }
                LaunchedEffect(unread) { if (unread > 0) lastUnread = unread }
                val shownUnread = if (unread > 0) unread else lastUnread
                AnimatedVisibility(
                    visible = unread > 0,
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (shownUnread > 99) "99+" else shownUnread.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(
        modifier = Modifier.padding(start = 86.dp, end = 20.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
    }
}
