package com.chatx.app.ui.screens.auth

import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.Icons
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
import com.chatx.app.ui.components.MIN_PASSWORD_LENGTH
import com.chatx.app.ui.components.isValidEmail

private const val MAX_NAME_LENGTH = 50

@Composable
fun SignUpScreen(
    onCodeSent: (email: String) -> Unit,
    onBackToLogin: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AuthScaffold(
        title = "Create account",
        subtitle = "Enter your name, email and a password. We will send a code to verify your email.",
        errorMessage = localError ?: state.errorMessage
    ) {
        AuthTextField(
            value = name,
            onValueChange = { name = it.take(MAX_NAME_LENGTH) },
            label = "Full name",
            leadingIcon = Icons.Filled.Person
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthTextField(
            value = email,
            onValueChange = { email = it },
            label = "Email",
            keyboardType = KeyboardType.Email
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthTextField(
            value = password,
            onValueChange = { password = it },
            label = "Password (at least $MIN_PASSWORD_LENGTH characters)",
            isPassword = true
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthButton(
            text = "Create account",
            onClick = {
                val cleanName = name.trim()
                val cleanEmail = email.trim()
                localError = when {
                    cleanName.isEmpty() -> "Please enter your name."
                    !isValidEmail(cleanEmail) -> "Please enter a valid email address."
                    password.length < MIN_PASSWORD_LENGTH ->
                        "Password must be at least $MIN_PASSWORD_LENGTH characters."
                    else -> null
                }
                if (localError == null) {
                    viewModel.signUp(cleanEmail, password, cleanName) {
                        onCodeSent(cleanEmail)
                    }
                }
            },
            isLoading = state.isLoading
        )
        TextButton(onClick = onBackToLogin) {
            Text("Already have an account? Log in")
        }
    }
}
