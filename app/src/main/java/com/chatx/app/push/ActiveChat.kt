package com.chatx.app.push

/** The chat currently on screen. Its messages do not need a notification. */
object ActiveChat {
    @Volatile
    var conversationId: String? = null
}
