package com.chatx.app.data.profile

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.hours

/**
 * Reads and writes the `profiles` table. RLS on the server enforces who can do what.
 */
@Singleton
class ProfileRepository @Inject constructor(
    private val client: SupabaseClient
) {
    private fun currentUserId(): String =
        client.auth.currentUserOrNull()?.id ?: throw IllegalStateException("Not signed in")

    suspend fun getMyProfile(): Profile {
        val uid = currentUserId()
        return client.from("profiles")
            .select { filter { eq("id", uid) } }
            .decodeSingle<Profile>()
    }

    /** Another user's profile. The server only allows this for people you share a chat with. */
    suspend fun getProfile(userId: String): Profile =
        client.from("profiles")
            .select { filter { eq("id", userId) } }
            .decodeSingle<Profile>()

    /** A temporary link to a profile picture (the picture's path is stored in `avatar_url`). */
    suspend fun avatarLink(path: String): String =
        client.storage.from("avatars").createSignedUrl(path, 1.hours)

    /**
     * Saves [jpeg] as the user's new profile picture and returns its storage path.
     * Every upload gets a new path, so apps never show an old cached picture; the previous file
     * is removed afterwards.
     */
    suspend fun uploadMyAvatar(jpeg: ByteArray): String {
        val uid = currentUserId()
        val previous = getMyProfile().avatarUrl
        val path = "$uid/${System.currentTimeMillis()}.jpg"
        client.storage.from("avatars").upload(path, jpeg) {
            upsert = false
            contentType = ContentType.Image.JPEG
        }
        try {
            client.from("profiles").update({ set("avatar_url", path) }) {
                filter { eq("id", uid) }
            }
        } catch (e: Exception) {
            removeAvatarFile(path) // not linked to the profile, so do not leave it behind
            throw e
        }
        if (previous != null && previous != path) removeAvatarFile(previous)
        return path
    }

    private suspend fun removeAvatarFile(path: String) {
        withContext(NonCancellable) {
            try {
                client.storage.from("avatars").delete(path)
            } catch (e: Exception) {
                // Best effort only.
            }
        }
    }

    suspend fun updateMyProfile(username: String, displayName: String, bio: String) {
        val uid = currentUserId()
        client.from("profiles").update({
            set("username", username)
            set("display_name", displayName)
            set("bio", bio)
        }) {
            filter { eq("id", uid) }
        }
    }

    /** Turns "last seen" on or off for everyone. Off also clears the stored value. */
    suspend fun setShowLastSeen(show: Boolean) {
        client.postgrest.rpc("set_show_last_seen", buildJsonObject { put("show", show) })
    }

    /**
     * Finds users whose username starts with [prefix] (3-20 characters).
     * Goes through the `search_profiles` database function, because profiles of
     * strangers cannot be read directly. The function also escapes LIKE wildcards.
     */
    suspend fun searchByUsername(prefix: String): List<Profile> {
        val params = buildJsonObject { put("prefix", prefix) }
        return client.postgrest.rpc("search_profiles", params).decodeList<Profile>()
    }
}
