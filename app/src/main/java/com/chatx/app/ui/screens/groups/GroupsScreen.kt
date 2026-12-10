package com.chatx.app.ui.screens.groups

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chatx.app.ui.components.EmptyState

@Composable
fun GroupsScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.Group,
        title = "No groups yet",
        message = "Groups you create or join will appear here.",
        modifier = modifier
    )
}
