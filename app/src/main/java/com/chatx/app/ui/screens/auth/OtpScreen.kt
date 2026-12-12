package com.chatx.app.ui.screens.auth

import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.chatx.app.ui.components.AuthButton
import com.chatx.app.ui.components.AuthScaffold
import com.chatx.app.ui.components.AuthTextField

/**
 * Enters a 6-digit code. Used for both sign-up verification and password reset.
 */
@Composable
fun OtpScreen(
    email: String,
    mode: OtpMode,
    onVerified: () -> Unit,
    onBack: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }

    AuthScaffold(
        title = if (mode == OtpMode.SIGNUP) "Verify your email" else "Enter reset code",
        subtitle = "We sent a verification code to $email",
        errorMessage = state.errorMessage,
        infoMessage = state.infoMessage
    ) {
        AuthTextField(
            value = code,
            onValueChange = { input -> code = input.filter { it.isDigit() }.take(8) },
            label = "Verification code",
            keyboardType = KeyboardType.Number,
            leadingIcon = Icons.Filled.Pin
        )
        Spacer(modifier = Modifier.height(24.dp))
        AuthButton(
            text = "Verify",
            onClick = {
                when (mode) {
                    OtpMode.SIGNUP -> viewModel.verifySignUp(email, code)
                    OtpMode.RECOVERY -> viewModel.verifyRecovery(email, code, onVerified)
                }
            },
            isLoading = state.isLoading
        )
        TextButton(
            onClick = { viewModel.resendCode(email, mode) },
            enabled = !state.isLoading
        ) {
            Text("Resend code")
        }
        TextButton(onClick = onBack) {
            Text("Back")
        }
    }
}
