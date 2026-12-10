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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.ui.components.AuthButton
import com.chatx.app.ui.components.AuthScaffold
import com.chatx.app.ui.components.AuthTextField
import com.chatx.app.ui.components.isValidEmail

@Composable
fun ForgotPasswordScreen(
    onCodeSent: (email: String) -> Unit,
    onBack: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var email by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AuthScaffold(
        title = "Forgot password",
        subtitle = "Enter your email. We will send a code to reset your password.",
        errorMessage = localError ?: state.errorMessage
    ) {
        AuthTextField(
            value = email,
            onValueChange = { email = it },
            label = "Email",
            keyboardType = KeyboardType.Email
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthButton(
            text = "Send code",
            onClick = {
                val cleanEmail = email.trim()
                localError = if (isValidEmail(cleanEmail)) null
                else "Please enter a valid email address."
                if (localError == null) {
                    viewModel.requestPasswordReset(cleanEmail) {
                        onCodeSent(cleanEmail)
                    }
                }
            },
            isLoading = state.isLoading
        )
        TextButton(onClick = onBack) {
            Text("Back to log in")
        }
    }
}
