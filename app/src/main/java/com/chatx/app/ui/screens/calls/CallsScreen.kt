package com.chatx.app.ui.screens.calls

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chatx.app.ui.components.EmptyState

@Composable
fun CallsScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.Call,
        title = "No calls yet",
        message = "Your call history will appear here.",
        modifier = modifier
    )
}
