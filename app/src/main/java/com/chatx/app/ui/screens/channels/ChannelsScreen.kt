package com.chatx.app.ui.screens.channels

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chatx.app.ui.components.EmptyState

@Composable
fun ChannelsScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.Campaign,
        title = "No channels yet",
        message = "Channels you follow or manage will appear here.",
        modifier = modifier
    )
}
