package com.chatx.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Colors the standard Material scheme has no slot for: chat bubbles and the chat background.
 * Use them as `MaterialTheme.chatX.outgoingBubble`.
 */
data class ChatXColors(
    /** Two colors for the soft gradient of the user's own bubbles. */
    val outgoingStart: Color,
    val outgoingEnd: Color,
    val onOutgoing: Color,
    /** Time and ticks inside an own bubble. */
    val onOutgoingMuted: Color,
    val incomingBubble: Color,
    val onIncoming: Color,
    val onIncomingMuted: Color,
    /** Behind the message list. */
    val chatBackground: Color,
    /** Read ticks: stays readable on the blue own bubble in both themes. */
    val readTick: Color
) {
    val outgoingBrush: Brush get() = Brush.linearGradient(listOf(outgoingStart, outgoingEnd))
}

val LightChatXColors = ChatXColors(
    outgoingStart = Color(0xFF3B78FF),
    outgoingEnd = Color(0xFF2458E8),
    onOutgoing = Color(0xFFFFFFFF),
    onOutgoingMuted = Color(0xB3FFFFFF),
    incomingBubble = Color(0xFFFFFFFF),
    onIncoming = Color(0xFF1A1C22),
    onIncomingMuted = Color(0xFF6B6F7A),
    chatBackground = Color(0xFFEEF1F9),
    readTick = Color(0xFF9FE6FF)
)

val DarkChatXColors = ChatXColors(
    outgoingStart = Color(0xFF2F5BD8),
    outgoingEnd = Color(0xFF2449B4),
    onOutgoing = Color(0xFFEAF0FF),
    onOutgoingMuted = Color(0xB3EAF0FF),
    incomingBubble = Color(0xFF23262D),
    onIncoming = Color(0xFFE3E2E8),
    onIncomingMuted = Color(0xFF9A9DA8),
    chatBackground = Color(0xFF0C0E13),
    readTick = Color(0xFF8FD8FF)
)

val LocalChatXColors = staticCompositionLocalOf { LightChatXColors }

/** `MaterialTheme.chatX` gives the chat-specific colors of the current theme. */
val MaterialTheme.chatX: ChatXColors
    @Composable
    get() = LocalChatXColors.current
