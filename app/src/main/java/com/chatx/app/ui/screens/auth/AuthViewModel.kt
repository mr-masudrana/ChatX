package com.chatx.app.ui.screens.auth

import androidx.lifecycle.viewModelScope
import com.chatx.app.data.auth.AuthRepository
import com.chatx.app.ui.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class OtpMode { SIGNUP, RECOVERY }

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repository: AuthRepository
) : BaseViewModel<AuthUiState>(AuthUiState()) {

    fun signUp(email: String, password: String, displayName: String, onSuccess: () -> Unit) =
        runAction(onSuccess) { repository.signUp(email, password, displayName) }

    fun login(email: String, password: String) =
        runAction { repository.login(email, password) }

    fun verifySignUp(email: String, code: String) =
        runAction { repository.verifySignUpCode(email, code) }

    fun requestPasswordReset(email: String, onSuccess: () -> Unit) =
        runAction(onSuccess) { repository.requestPasswordReset(email) }

    fun verifyRecovery(email: String, code: String, onSuccess: () -> Unit) =
        runAction(onSuccess) { repository.verifyRecoveryCode(email, code) }

    fun setNewPassword(password: String, onSuccess: () -> Unit) =
        runAction(onSuccess) { repository.updatePassword(password) }

    fun resendCode(email: String, mode: OtpMode) =
        runAction(
            onSuccess = { setState { it.copy(infoMessage = "A new code has been sent.") } }
        ) {
            when (mode) {
                OtpMode.SIGNUP -> repository.resendSignUpCode(email)
                OtpMode.RECOVERY -> repository.requestPasswordReset(email)
            }
        }

    fun signOut(onSuccess: () -> Unit = {}) =
        runAction(onSuccess) { repository.signOut() }

    private fun runAction(
        onSuccess: () -> Unit = {},
        block: suspend () -> Unit
    ) {
        viewModelScope.launch {
            setState { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            try {
                block()
                setState { it.copy(isLoading = false) }
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setState {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Something went wrong. Please try again."
                    )
                }
            }
        }
    }
}
