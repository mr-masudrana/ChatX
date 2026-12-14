package com.chatx.app.push

/** The latest FCM token, kept until it can be saved for the signed-in user. */
object PushTokenStore {
    @Volatile
    var pending: String? = null
}
