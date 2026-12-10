package com.chatx.app.data.profile

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.result.decodeList
import io.github.jan.supabase.postgrest.result.decodeSingle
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

    /** Finds users whose username starts with [prefix]. The caller must sanitize the prefix. */
    suspend fun searchByUsername(prefix: String): List<Profile> {
        val me = currentUserId()
        return client.from("profiles")
            .select {
                filter {
                    ilike("username", "$prefix%")
                    neq("id", me)
                }
                limit(20)
            }
            .decodeList<Profile>()
    }
}
