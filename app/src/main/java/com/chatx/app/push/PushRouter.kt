package com.chatx.app.push

import kotlinx.coroutines.flow.MutableStateFlow

/** A chat to open because the user tapped a notification: (other user's id, display name). */
object PushRouter {
    val pending = MutableStateFlow<Pair<String, String>?>(null)

    fun clear() {
        pending.value = null
    }
}
