package com.chatx.app.data.auth

import android.content.Context
import android.content.SharedPreferences
import com.chatx.app.data.security.SecurePrefs
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

/**
 * Stores the Supabase session (access and refresh tokens) in encrypted preferences.
 * If encrypted storage is unavailable the session is simply not persisted.
 */
class EncryptedSessionManager(context: Context) : SessionManager {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }

    // Lazy, so the Keystore work happens off the main thread, on first use.
    private val prefs: SharedPreferences? by lazy { SecurePrefs.open(appContext, FILE_NAME) }

    override suspend fun saveSession(session: UserSession) {
        val raw = json.encodeToString(UserSession.serializer(), session)
        prefs?.edit()?.putString(KEY_SESSION, raw)?.apply()
    }

    override suspend fun loadSession(): UserSession? {
        val raw = prefs?.getString(KEY_SESSION, null) ?: return null
        return try {
            json.decodeFromString(UserSession.serializer(), raw)
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun deleteSession() {
        prefs?.edit()?.remove(KEY_SESSION)?.apply()
    }

    private companion object {
        const val FILE_NAME = "chatx_secure_session"
        const val KEY_SESSION = "session"
    }
}
