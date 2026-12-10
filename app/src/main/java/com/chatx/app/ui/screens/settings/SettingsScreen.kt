package com.chatx.app.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chatx.app.ui.components.EmptyState

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Filled.Settings,
        title = "Settings",
        message = "Account, privacy and app preferences will appear here.",
        modifier = modifier
    )
}
