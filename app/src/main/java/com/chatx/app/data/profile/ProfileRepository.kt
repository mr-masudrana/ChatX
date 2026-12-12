package com.chatx.app.data.profile

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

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
