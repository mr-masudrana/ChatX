package com.chatx.app.data.auth

import android.content.Context
import com.chatx.app.data.security.SecureStore
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

/**
 * Stores the Supabase session (access and refresh tokens) encrypted with a Keystore key.
 * If encrypted storage is unavailable the session is simply not persisted.
 */
class EncryptedSessionManager(context: Context) : SessionManager {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    // Lazy, so the Keystore work happens off the main thread, on first use.
    private val store: SecureStore? by lazy { SecureStore.open(appContext, FILE_NAME) }

    override suspend fun saveSession(session: UserSession) {
        val raw = json.encodeToString(UserSession.serializer(), session)
        store?.putString(KEY_SESSION, raw)
    }

    override suspend fun loadSession(): UserSession? {
        val raw = store?.getString(KEY_SESSION) ?: return null
        return try {
            json.decodeFromString(UserSession.serializer(), raw)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun deleteSession() {
        store?.remove(KEY_SESSION)
    }

    private companion object {
        const val FILE_NAME = "chatx_secure_session"
        const val KEY_SESSION = "session"
    }
}
