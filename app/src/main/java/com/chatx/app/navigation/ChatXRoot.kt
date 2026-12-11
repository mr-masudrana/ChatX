package com.chatx.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.jan.supabase.auth.status.SessionStatus

/**
 * Chooses between the auth flow and the main app based on the session.
 */
@Composable
fun ChatXRoot(viewModel: SessionViewModel = hiltViewModel()) {
    val status by viewModel.sessionStatus.collectAsState()
    val recovery by viewModel.recoveryInProgress.collectAsState()

    when {
        status is SessionStatus.Initializing -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        // RefreshFailure means the token could not be refreshed (usually offline). The session is
        // still stored and is retried automatically, so keep showing the app and its saved chats.
        (status is SessionStatus.Authenticated || status is SessionStatus.RefreshFailure) && !recovery ->
            ChatXNavHost()
        else -> AuthNavHost()
    }
}
