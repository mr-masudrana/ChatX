package com.chatx.app.ui.screens.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.ui.components.AuthButton
import com.chatx.app.ui.components.AuthScaffold
import com.chatx.app.ui.components.AuthTextField

@Composable
fun LoginScreen(
    onSignUpClick: () -> Unit,
    onForgotPasswordClick: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    AuthScaffold(
        title = "Welcome back",
        subtitle = "Log in to continue to ChatX",
        errorMessage = state.errorMessage
    ) {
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
            label = "Password",
            isPassword = true
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthButton(
            text = "Log in",
            onClick = { viewModel.login(email.trim(), password) },
            isLoading = state.isLoading
        )
        TextButton(onClick = onForgotPasswordClick) {
            Text("Forgot password?")
        }
        TextButton(onClick = onSignUpClick) {
            Text("Don't have an account? Sign up")
        }
    }
}
