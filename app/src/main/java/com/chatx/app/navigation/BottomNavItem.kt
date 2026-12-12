package com.chatx.app.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call as CallOutlined
import androidx.compose.material.icons.outlined.Campaign as CampaignOutlined
import androidx.compose.material.icons.outlined.Chat as ChatOutlined
import androidx.compose.material.icons.outlined.Group as GroupOutlined
import androidx.compose.material.icons.outlined.Settings as SettingsOutlined
import androidx.compose.ui.graphics.vector.ImageVector

enum class BottomNavItem(
    val route: String,
    val label: String,
    /** Shown when the tab is selected. */
    val icon: ImageVector,
    /** Shown when the tab is not selected. */
    val outlinedIcon: ImageVector,
    /** False for tabs that are only placeholders: they stay out of the bottom bar until built. */
    val ready: Boolean = true
) {
    Chats(route = "chats", label = "Chats", icon = Icons.Filled.Chat, outlinedIcon = Icons.Outlined.ChatOutlined),
    Groups(route = "groups", label = "Groups", icon = Icons.Filled.Group, outlinedIcon = Icons.Outlined.GroupOutlined, ready = false),
    Channels(route = "channels", label = "Channels", icon = Icons.Filled.Campaign, outlinedIcon = Icons.Outlined.CampaignOutlined, ready = false),
    Calls(route = "calls", label = "Calls", icon = Icons.Filled.Call, outlinedIcon = Icons.Outlined.CallOutlined, ready = false),
    Settings(route = "settings", label = "Settings", icon = Icons.Filled.Settings, outlinedIcon = Icons.Outlined.SettingsOutlined)
}
