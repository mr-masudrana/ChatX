package com.chatx.app.data.auth

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only place in the app that talks to Supabase Auth.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val client: SupabaseClient
) {
    private val auth get() = client.auth

    // True while a password reset is in progress. The reset flow creates a
    // temporary session, and the app must not switch to the main screens yet.
    private val _recoveryInProgress = MutableStateFlow(false)
    val recoveryInProgress: StateFlow<Boolean> = _recoveryInProgress.asStateFlow()

    val sessionStatus: Flow<SessionStatus> get() = auth.sessionStatus

    suspend fun signUp(email: String, password: String, displayName: String) {
        auth.signUpWith(Email) {
            this.email = email
            this.password = password
            // Stored in the user's auth metadata. A profile table will read it later.
            data = buildJsonObject {
                put("display_name", displayName)
            }
        }
    }

    suspend fun login(email: String, password: String) {
        // A normal login must never be treated as a password-reset session.
        _recoveryInProgress.value = false
        auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    suspend fun resendSignUpCode(email: String) {
        auth.resendEmail(type = OtpType.Email.SIGNUP, email = email)
    }

    suspend fun verifySignUpCode(email: String, code: String) {
        auth.verifyEmailOtp(type = OtpType.Email.SIGNUP, email = email, token = code)
    }

    suspend fun requestPasswordReset(email: String) {
        auth.resetPasswordForEmail(email)
    }

    suspend fun verifyRecoveryCode(email: String, code: String) {
        _recoveryInProgress.value = true
        try {
            auth.verifyEmailOtp(type = OtpType.Email.RECOVERY, email = email, token = code)
        } catch (e: Exception) {
            _recoveryInProgress.value = false
            throw e
        }
    }

    suspend fun updatePassword(newPassword: String) {
        auth.updateUser {
            password = newPassword
        }
        _recoveryInProgress.value = false
    }

    suspend fun signOut() {
        auth.signOut()
        _recoveryInProgress.value = false
    }
}
