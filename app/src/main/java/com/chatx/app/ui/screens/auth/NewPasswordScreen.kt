package com.chatx.app.ui.screens.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.ui.components.AuthButton
import com.chatx.app.ui.components.AuthScaffold
import com.chatx.app.ui.components.AuthTextField
import com.chatx.app.ui.components.MIN_PASSWORD_LENGTH

@Composable
fun NewPasswordScreen(
    onCancelled: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AuthScaffold(
        title = "Set new password",
        subtitle = "Choose a new password for your account.",
        errorMessage = localError ?: state.errorMessage
    ) {
        AuthTextField(
            value = password,
            onValueChange = { password = it },
            label = "New password (at least $MIN_PASSWORD_LENGTH characters)",
            isPassword = true
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthTextField(
            value = confirm,
            onValueChange = { confirm = it },
            label = "Confirm new password",
            isPassword = true
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthButton(
            text = "Save password",
            onClick = {
                localError = when {
                    password.length < MIN_PASSWORD_LENGTH ->
                        "Password must be at least $MIN_PASSWORD_LENGTH characters."
                    password != confirm -> "Passwords do not match."
                    else -> null
                }
                if (localError == null) {
                    viewModel.setNewPassword(password) {}
                }
            },
            isLoading = state.isLoading
        )
        TextButton(onClick = { viewModel.signOut(onSuccess = onCancelled) }) {
            Text("Cancel")
        }
    }
}
