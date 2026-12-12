package com.chatx.app.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    /** False for tabs that are only placeholders: they stay out of the bottom bar until built. */
    val ready: Boolean = true
) {
    Chats(route = "chats", label = "Chats", icon = Icons.Filled.Chat),
    Groups(route = "groups", label = "Groups", icon = Icons.Filled.Group, ready = false),
    Channels(route = "channels", label = "Channels", icon = Icons.Filled.Campaign, ready = false),
    Calls(route = "calls", label = "Calls", icon = Icons.Filled.Call, ready = false),
    Settings(route = "settings", label = "Settings", icon = Icons.Filled.Settings)
}
